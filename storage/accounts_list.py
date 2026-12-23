import json
import os
import sys
import urllib.error
import urllib.request
from datetime import datetime

BASE = "http://127.0.0.1:8088"
TOKEN = open(os.path.join(os.path.expanduser("~"), "rafiq-server", "token"), encoding="utf-8").read().strip()


def call(path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(BASE + path, data=data,
                                     headers={"X-Token": TOKEN, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            return response.status, json.loads(response.read() or b"{}")
    except urllib.error.HTTPError as error:
        try:
            return error.code, json.loads(error.read() or b"{}")
        except Exception:
            return error.code, {"error": "رد مش JSON"}
    except Exception as error:
        return 0, {"error": str(error)}


def when(ms):
    if not ms:
        return "—"
    try:
        return datetime.fromtimestamp(ms / 1000).strftime("%Y-%m-%d %H:%M")
    except Exception:
        return "—"


code, body = call("/admin/accounts")
if code != 200:
    print("فشل:", code, body.get("error"))
    sys.exit(1)
accounts = body.get("accounts") or []
print("إجمالي الحسابات:", body.get("total"))
print("حسب النطاق:", json.dumps(body.get("by_domain") or {}, ensure_ascii=False))
example = [item for item in accounts if (item.get("email") or "").endswith("@example.com")]
others = [item for item in accounts if not (item.get("email") or "").endswith("@example.com")]
print()
print("=== حسابات @example.com (%d) ===" % len(example))
for item in example:
    print("  %s | %s | اتعمل %s | آخر دخول %s | %s" % (
        item.get("uid"), item.get("email"), when(item.get("created_at")),
        when(item.get("last_login_at")), ",".join(item.get("providers") or []) or "—"))
print()
print("=== حسابات تانية — مش هتلمس (%d) ===" % len(others))
for item in others:
    print("  %s | %s | اتعمل %s | آخر دخول %s | %s" % (
        item.get("uid"), item.get("email"), when(item.get("created_at")),
        when(item.get("last_login_at")), ",".join(item.get("providers") or []) or "—"))
