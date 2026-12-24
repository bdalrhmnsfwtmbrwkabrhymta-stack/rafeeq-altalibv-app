#!/bin/bash
# setup-maint v15: confirm the posts tables exist and are empty
set -u
python3 - <<'PY'
import json, os, sqlite3
cfg = json.load(open(os.path.expanduser("~/rafiq-server/config.json"), encoding="utf-8"))
code = str(cfg.get("admin_setup_code") or "")
print("admin_phone       =", cfg.get("admin_phone"))
print("admin_uid         =", cfg.get("admin_uid"))
print("admin_setup_used  =", cfg.get("admin_setup_used"))
print("setup_code_intact =", code == "VWM39Z0RUKRO9FWQ")
print("secret_hash_set   =", bool(cfg.get("admin_secret_hash")))
path = os.path.expanduser("~/rafiq-server/data/chat.db")
conn = sqlite3.connect("file:%s?mode=ro" % path, uri=True)
for table in ("posts", "post_likes", "post_comments"):
    row = conn.execute("SELECT name FROM sqlite_master WHERE type='table' AND name=?", (table,)).fetchone()
    if not row:
        print(table, "-> MISSING")
        continue
    cols = [r[1] for r in conn.execute("PRAGMA table_info(%s)" % table)]
    count = conn.execute("SELECT COUNT(*) FROM %s" % table).fetchone()[0]
    print("%s -> OK rows=%d cols=%s" % (table, count, ", ".join(cols)))
print("indexes:", ", ".join(r[0] for r in conn.execute(
    "SELECT name FROM sqlite_master WHERE type='index' AND tbl_name IN ('posts','post_likes','post_comments')")))
conn.close()
PY
echo "MAINT15_DONE"
