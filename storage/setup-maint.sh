#!/bin/bash
# setup-maint v13: confirm the videos table exists and nothing was left behind
set -u
python3 - <<'PY'
import glob, json, os, sqlite3
cfg = json.load(open(os.path.expanduser("~/rafiq-server/config.json"), encoding="utf-8"))
code = str(cfg.get("admin_setup_code") or "")
print("admin_phone       =", cfg.get("admin_phone"))
print("admin_uid         =", cfg.get("admin_uid"))
print("admin_setup_used  =", cfg.get("admin_setup_used"))
print("setup_code_intact =", code == "VWM39Z0RUKRO9FWQ")
print("secret_hash_set   =", bool(cfg.get("admin_secret_hash")))
for path in glob.glob(os.path.expanduser("~/rafiq-server/*.db")):
    try:
        conn = sqlite3.connect("file:%s?mode=ro" % path, uri=True)
        row = conn.execute(
            "SELECT name FROM sqlite_master WHERE type='table' AND name='videos'").fetchone()
        if row:
            cols = [r[1] for r in conn.execute("PRAGMA table_info(videos)")]
            count = conn.execute("SELECT COUNT(*) FROM videos").fetchone()[0]
            print("%s: videos table OK, rows=%d" % (os.path.basename(path), count))
            print("   columns:", ", ".join(cols))
            idx = [r[0] for r in conn.execute(
                "SELECT name FROM sqlite_master WHERE type='index' AND tbl_name='videos'")]
            print("   indexes:", ", ".join(idx))
        else:
            print(os.path.basename(path), ": no videos table")
        conn.close()
    except Exception as error:
        print(os.path.basename(path), "err:", error)
PY
echo "MAINT13_DONE"
