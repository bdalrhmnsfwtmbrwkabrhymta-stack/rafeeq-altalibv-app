#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Rafiq server watchdog - runs from cron every minute.

Checks the storage server, the local model, the bot service, disk, memory, the
newest backup, tailscale and the media folder. Only a fixed whitelist of safe
actions can run; nothing from the outside picks a command. The local model is
watched, never started here: llm/run-llama.sh from cron is its single supervisor. When something is wrong it asks the local model for a
two-line summary (Egyptian Arabic) and stores it with the alert - if the model is
down the alert is kept with summary=null.

State:  ~/rafiq-server/watchdog-state.json
Log:    ~/rafiq-server/watchdog.log
"""

import errno
import glob
import json
import os
import shutil
import signal
import subprocess
import sys
import time
import urllib.request

APP = os.environ.get("RAFIQ_HOME") or "/home/et/rafiq-server"
STATE_PATH = os.path.join(APP, "watchdog-state.json")
LOG_PATH = os.path.join(APP, "watchdog.log")
LOCK_PATH = os.path.join(APP, "watchdog.lock")

STORAGE_HEALTH = "http://127.0.0.1:8088/health"
LLM_HEALTH = "http://127.0.0.1:9931/health"
LLM_CHAT = "http://127.0.0.1:9931/v1/chat/completions"
LLM_MODEL = "qwen2.5-0.5b-instruct"

DISK_MIN_BYTES = 2 * 1024 * 1024 * 1024      # act below 2 GB free on /
MEM_MIN_KB = 120 * 1024                       # alert below 120 MB available
BACKUP_MAX_AGE_SEC = 30 * 60 * 60             # newest backup must be < 30 hours
LOG_MAX_AGE_SEC = 7 * 24 * 60 * 60            # delete *.log older than 7 days
TMP_MAX_AGE_SEC = 24 * 60 * 60                # delete /tmp/rafiq-* older than 1 day
MAX_ATTEMPTS_PER_HOUR = 6
FAILS_BEFORE_ACTION = 3          # 3 دورات فاشلة ورا بعض قبل أي لمس
RESTART_VERIFY_SECONDS = 15      # بعد الريستارت: نقيس تاني قبل ما نقول نجح
STUCK_ALERT_EVERY = 900          # لو لسه واقع: تنبيه كل ١٥ دقيقة، مش سكوت
MODEL_SUMMARY_TIMEOUT = 20       # الموديل المحلي ملخص تجميلي — ميعطلش الحارس
KEEP_ACTIONS = 20
KEEP_ALERTS = 20

PROBLEMS = {
    "storage_down": "storage server /health is not answering",
    "storage_stuck": "storage server is up but not answering /health after a restart",
    "llm_down": "local model on 9931 is not answering",
    "bot_down": "mutaalim-bot service is not active",
    "disk_low": "free space on / is under 2 GB",
    "mem_low": "available memory is very low",
    "backup_old": "newest backup is older than 30 hours",
    "tailscale_down": "tailscale is not reporting a healthy status",
    "media_missing": "the media folder is missing or empty",
}


def tailscale_state():
    """(ok, detail). ok is True/False, or None when we are not allowed to look.

    `tailscale status` needs access to the root-owned tailscaled socket, so an
    unprivileged user often gets EACCES. systemd answers is-active for any user,
    so ask that first and only fall back to the CLI.
    """
    for unit in ("tailscaled", "tailscaled.service"):
        try:
            done = subprocess.run(["systemctl", "is-active", unit],
                                  stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                                  timeout=6)
        except Exception:  # noqa: BLE001
            continue
        text = done.stdout.decode("utf-8", "replace").strip()
        if text in ("active", "reloading", "inactive", "failed", "activating"):
            return text in ("active", "reloading", "activating"), "systemd:" + text
    try:
        done = subprocess.run(["tailscale", "status"], stdout=subprocess.PIPE,
                              stderr=subprocess.STDOUT, timeout=8)
    except PermissionError as error:
        return None, "unavailable:%s" % str(error)[:100]
    except Exception as error:  # noqa: BLE001
        return None, "unavailable:%s" % str(error)[:100]
    text = done.stdout.decode("utf-8", "replace").strip()
    first = text.splitlines()[0][:140] if text else ""
    if "permission denied" in first.lower() or "access denied" in first.lower():
        return None, "unavailable:" + first
    return done.returncode == 0, first


def media_state():
    root = os.environ.get("RAFIQ_MEDIA") or os.path.join(APP, "media")
    files = 0
    total = 0
    if os.path.isdir(root):
        for folder, _dirs, names in os.walk(root, followlinks=False):
            for name in names:
                path = os.path.join(folder, name)
                if os.path.islink(path):
                    continue
                try:
                    total += os.path.getsize(path)
                except OSError:
                    continue
                files += 1
    return {"exists": os.path.isdir(root), "files": files, "bytes": total}


def should_alert(state, problem, every=1800):
    """True when this problem has not been alerted in the last `every` seconds."""
    cutoff = now() - every
    for alert in reversed(state.get("alerts") or []):
        if not isinstance(alert, dict):
            continue
        if alert.get("problem") == problem:
            return int(alert.get("at") or 0) < cutoff
    return True


def now():
    return int(time.time())


def stamp():
    return time.strftime("%Y-%m-%dT%H:%M:%S", time.localtime())


def log(line):
    try:
        with open(LOG_PATH, "a", encoding="utf-8") as handle:
            handle.write("[%s] %s\n" % (stamp(), line))
    except OSError:
        pass


def load_state():
    try:
        with open(STATE_PATH, "r", encoding="utf-8") as handle:
            state = json.load(handle)
        if not isinstance(state, dict):
            state = {}
    except (OSError, ValueError):
        state = {}
    state.setdefault("attempts", {})
    state.setdefault("actions", [])
    state.setdefault("alerts", [])
    return state


def save_state(state):
    tmp = STATE_PATH + ".tmp"
    try:
        with open(tmp, "w", encoding="utf-8") as handle:
            json.dump(state, handle, ensure_ascii=False, indent=1)
        os.replace(tmp, STATE_PATH)
    except OSError as error:
        log("state save failed: %s" % error)


def http_ok(url, timeout=5):
    try:
        with urllib.request.urlopen(url, timeout=timeout) as response:
            body = response.read(20000).decode("utf-8", "replace")
            if response.status != 200:
                return False, "status %s" % response.status
            if '"ok": true' in body or '"ok":true' in body or '"ok":true ' in body:
                return True, "ok"
            return True, "200"
    except Exception as error:  # noqa: BLE001 - any failure means "not answering"
        return False, str(error)[:200]


def systemctl_is_active(unit):
    try:
        done = subprocess.run(["systemctl", "is-active", unit],
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              timeout=15)
        return done.stdout.decode("utf-8", "replace").strip() or "unknown"
    except Exception as error:  # noqa: BLE001
        return "error: %s" % str(error)[:120]


def read_meminfo_kb(key):
    try:
        with open("/proc/meminfo", "r", encoding="utf-8", errors="replace") as handle:
            for line in handle:
                if line.startswith(key + ":"):
                    parts = line.split()
                    if len(parts) >= 2 and parts[1].isdigit():
                        return int(parts[1])
    except OSError:
        return None
    return None


def newest_backup_age():
    paths = glob.glob(os.path.join(APP, "backups", "*"))
    newest = 0
    for path in paths:
        try:
            mtime = int(os.path.getmtime(path))
        except OSError:
            continue
        if mtime > newest:
            newest = mtime
    if not newest:
        return None
    return now() - newest


def bot_pids():
    """pids of python processes running APP/bot.py - never anything else."""
    target = os.path.join(APP, "bot.py")
    found = []
    try:
        entries = os.listdir("/proc")
    except OSError:
        return found
    for entry in entries:
        if not entry.isdigit():
            continue
        try:
            with open("/proc/%s/cmdline" % entry, "rb") as handle:
                raw = handle.read(4096)
        except OSError:
            continue
        parts = [part.decode("utf-8", "replace") for part in raw.split(b"\x00") if part]
        if not parts or target not in parts:
            continue
        first = os.path.basename(parts[0])
        if first == "python3" or first == "python" or first.startswith("python3."):
            found.append(int(entry))
    return found


def tail_of(path, lines=40):
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as handle:
            return "".join(handle.readlines()[-lines:])
    except OSError:
        return ""


def problem_log(problem):
    if problem == "llm_down":
        return os.path.join(APP, "llm", "llm.log")
    if problem == "bot_down":
        return os.path.join(APP, "bot.log")
    return os.path.join(APP, "server.log")


def ask_model(problem, tail):
    """Two-line summary from the local model. Returns None if it does not answer."""
    prompt = ("You are a server operator. Read these log lines and answer in Egyptian "
              "Arabic: one line describing the problem, one line with the likely cause. "
              "No lists, no markdown.\n\nPROBLEM: %s\n\nLOG:\n%s" % (problem, tail))
    payload = json.dumps({
        "model": LLM_MODEL,
        "messages": [{"role": "user", "content": prompt}],
        "max_tokens": 120,
    }).encode("utf-8")
    request = urllib.request.Request(LLM_CHAT, data=payload,
                                     headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=MODEL_SUMMARY_TIMEOUT) as response:
            body = json.loads(response.read().decode("utf-8", "replace"))
        text = body["choices"][0]["message"]["content"].strip()
        return text[:600] or None
    except Exception:  # noqa: BLE001 - the alert must survive without the model
        return None


# ---------------- allowed actions (fixed whitelist, nothing from outside) ----------------

def action_restart_storage():
    """Restart the storage unit. Cron runs as et, so try sudo -n first and fall
    back to a plain systemctl (works when a polkit rule allows it)."""
    commands = [["sudo", "-n", "systemctl", "restart", "mutaalim-storage"],
                ["systemctl", "restart", "mutaalim-storage"]]
    last = "no attempt"
    for command in commands:
        try:
            done = subprocess.run(command, stdout=subprocess.PIPE,
                                  stderr=subprocess.STDOUT, timeout=120)
        except Exception as error:  # noqa: BLE001
            last = "exception via %s: %s" % (command[0], str(error)[:120])
            continue
        text = done.stdout.decode("utf-8", "replace").strip()[:140]
        if done.returncode == 0:
            return True, "exit 0 via %s %s" % (command[0], text)
        last = "exit %s via %s %s" % (done.returncode, command[0], text)
    return False, last


def action_restart_bot():
    pids = bot_pids()
    if not pids:
        return False, "no bot process to stop"
    for pid in pids:
        try:
            os.kill(pid, signal.SIGTERM)
        except OSError as error:
            return False, "kill %s failed: %s" % (pid, error)
    time.sleep(6)
    alive = bot_pids()
    return (not alive), "stopped %s, running now: %s" % (pids, alive)


def action_clean_logs():
    cutoff = now() - LOG_MAX_AGE_SEC
    removed = 0
    for path in glob.glob(os.path.join(APP, "*.log")):
        try:
            if os.path.getmtime(path) < cutoff:
                os.remove(path)
                removed += 1
        except OSError:
            continue
    return True, "removed %d old log file(s)" % removed


def action_clean_tmp():
    cutoff = now() - TMP_MAX_AGE_SEC
    removed = 0
    for path in glob.glob("/tmp/rafiq-*"):
        try:
            if os.path.getmtime(path) < cutoff:
                if os.path.isdir(path):
                    shutil.rmtree(path, ignore_errors=True)
                else:
                    os.remove(path)
                removed += 1
        except OSError:
            continue
    return True, "removed %d old /tmp/rafiq-* item(s)" % removed


ACTIONS = {
    "storage_down": ("restart-storage", action_restart_storage),
    "bot_down": ("restart-bot", action_restart_bot),
    "disk_low": ("clean-logs", action_clean_logs),
    "disk_low_tmp": ("clean-tmp", action_clean_tmp),
}


def attempts_last_hour(state, problem):
    cutoff = now() - 3600
    stamps = [int(value) for value in state["attempts"].get(problem, []) if int(value) >= cutoff]
    state["attempts"][problem] = stamps
    return stamps


def run_action(state, problem, key):
    name, function = ACTIONS[key]
    stamps = attempts_last_hour(state, problem)
    if len(stamps) >= MAX_ATTEMPTS_PER_HOUR:
        log("check=%s action=%s skipped=limit(%d/h)" % (problem, name, MAX_ATTEMPTS_PER_HOUR))
        return False, "limit reached"
    stamps.append(now())
    state["attempts"][problem] = stamps
    try:
        ok, detail = function()
    except Exception as error:  # noqa: BLE001
        ok, detail = False, "exception: %s" % str(error)[:200]
    record = {"at": now(), "problem": problem, "action": name,
              "ok": bool(ok), "detail": detail}
    state["actions"].append(record)
    state["actions"] = state["actions"][-KEEP_ACTIONS:]
    log("check=%s action=%s result=%s %s" % (problem, name, "ok" if ok else "fail", detail))
    return ok, detail


def add_alert(state, problem, detail, skip_model=False):
    # وقت عطل التخزين منسألش الموديل: الرد بياخد وقت والحارس بيقفل الـlock بيه
    tail = "" if skip_model else tail_of(problem_log(problem), 40)
    summary = ask_model(PROBLEMS.get(problem, problem), tail) if tail else None
    alert = {"at": now(), "problem": problem, "detail": detail, "summary": summary}
    state["alerts"].append(alert)
    state["alerts"] = state["alerts"][-KEEP_ALERTS:]
    log("alert=%s detail=%s summary=%s" % (problem, detail, "yes" if summary else "null"))
    return alert


def main():
    try:
        lock = open(LOCK_PATH, "w")
    except OSError:
        return 0
    try:
        import fcntl
        fcntl.flock(lock.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
    except (ImportError, OSError) as error:
        if getattr(error, "errno", None) == errno.EAGAIN:
            return 0
    except Exception:  # noqa: BLE001
        pass

    state = load_state()
    checks = {}

    storage_ok, storage_detail = http_ok(STORAGE_HEALTH)
    checks["storage"] = {"ok": storage_ok, "detail": storage_detail}
    llm_ok, llm_detail = http_ok(LLM_HEALTH)
    checks["llm"] = {"ok": llm_ok, "detail": llm_detail}
    bot_state = systemctl_is_active("mutaalim-bot")
    checks["bot"] = {"active": bot_state, "ok": bot_state == "active"}
    try:
        usage = shutil.disk_usage("/")
        free_bytes = usage.free
    except OSError:
        free_bytes = 0
    checks["disk"] = {"free_bytes": free_bytes, "ok": free_bytes >= DISK_MIN_BYTES}
    mem_available = read_meminfo_kb("MemAvailable")
    checks["memory"] = {"available_kb": mem_available,
                        "ok": (mem_available is None) or (mem_available >= MEM_MIN_KB)}
    backup_age = newest_backup_age()
    checks["backup"] = {"age_seconds": backup_age,
                        "ok": (backup_age is not None) and (backup_age <= BACKUP_MAX_AGE_SEC)}
    ts_ok, ts_detail = tailscale_state()
    checks["tailscale"] = {"ok": ts_ok, "detail": ts_detail}
    media = media_state()
    checks["media"] = {"ok": media["files"] > 0, "files": media["files"],
                       "bytes": media["bytes"], "exists": media["exists"]}

    # a check has to fail twice in a row before anything is touched
    state["checks"] = checks
    state["checked_at"] = now()
    fails = state.setdefault("fails", {})
    # الحفظ قبل أي إجراء: لو الحارس نفسه وقع في نص الدورة، العدّاد ما يضيعش
    save_state(state)

    def fail_count(name, flag="ok"):
        """عدد الدورات الفاشلة ورا بعض. بيترجع لصفر أول ما يبقى سليم."""
        if checks[name].get(flag) is False:
            fails[name] = int(fails.get(name) or 0) + 1
        else:
            fails[name] = 0
        return fails[name]

    # العدّاد بيتحسب مرة واحدة كل دورة — لو سيبناه جوه الشرط، النجاح مش بيصفّره
    n_storage = fail_count("storage")
    n_llm = fail_count("llm")
    n_bot = fail_count("bot")

    if not storage_ok and n_storage >= FAILS_BEFORE_ACTION:
        ok, detail = run_action(state, "storage_down", "storage_down")
        # الريستارت مش دليل على الشفاء: نقيس بنفسنا بعد ١٥ ثانية
        time.sleep(RESTART_VERIFY_SECONDS)
        back, back_detail = http_ok(STORAGE_HEALTH)
        log("post-restart storage=%s %s" % ("ok" if back else "fail", back_detail))
        if back:
            fails["storage"] = 0
            checks["storage"] = {"ok": True, "detail": "recovered by restart"}
        else:
            if should_alert(state, "storage_down", STUCK_ALERT_EVERY):
                add_alert(state, "storage_down",
                          "restart did not fix it (action=%s %s) health=%s"
                          % ("ok" if ok else "fail", detail, back_detail),
                          skip_model=True)
            if should_alert(state, "storage_stuck", STUCK_ALERT_EVERY):
                add_alert(state, "storage_stuck",
                          "still not answering after restart; needs a human "
                          "(action=%s %s)" % ("ok" if ok else "fail", detail),
                          skip_model=True)
    if not llm_ok and n_llm >= FAILS_BEFORE_ACTION:
        # One supervisor only. llm/run-llama.sh from cron owns the model: it has the
        # memory cap, the same -c 1024 and a 2-minute cadence, which is faster than
        # this loop anyway. A second llama-server started from here used -c 2048 with
        # no cap, and the two used to kill each other. So: record it and let cron fix it.
        add_alert(state, "llm_down",
                  "health on %s failed; the cron wrapper owns the restart" % LLM_HEALTH)
    if checks["bot"]["ok"] is False and n_bot >= FAILS_BEFORE_ACTION:
        ok, detail = run_action(state, "bot_down", "bot_down")
        if not ok:
            add_alert(state, "bot_down", detail)
    if checks["disk"]["ok"] is False:
        ok, detail = run_action(state, "disk_low", "disk_low")
        run_action(state, "disk_low", "disk_low_tmp")
        if not ok:
            add_alert(state, "disk_low", detail)
    if checks["memory"]["ok"] is False:
        add_alert(state, "mem_low", "MemAvailable=%s kB" % mem_available)
    if checks["backup"]["ok"] is False:
        add_alert(state, "backup_old", "age=%s s" % backup_age)
    if checks["tailscale"]["ok"] is False and should_alert(state, "tailscale_down"):
        add_alert(state, "tailscale_down", ts_detail)
    if checks["media"]["ok"] is False and should_alert(state, "media_missing"):
        add_alert(state, "media_missing", "files=%s bytes=%s exists=%s"
                  % (media["files"], media["bytes"], media["exists"]))

    save_state(state)
    log("checked storage=%s llm=%s bot=%s disk_gb=%.1f mem_mb=%s backup_h=%s ts=%s media=%s" % (
        "ok" if storage_ok else "fail",
        "ok" if llm_ok else "fail",
        bot_state,
        free_bytes / (1024.0 ** 3),
        None if mem_available is None else mem_available // 1024,
        None if backup_age is None else round(backup_age / 3600.0, 1),
        {True: "ok", False: "fail"}.get(ts_ok, "unknown"),
        media["files"],
    ))
    return 0


if __name__ == "__main__":
    sys.exit(main())
