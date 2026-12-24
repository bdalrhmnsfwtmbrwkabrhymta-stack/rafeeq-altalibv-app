#!/bin/bash
# setup-maint v12: confirm config intact and no test messages were left behind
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
print("--- recent cohort messages ---")
for path in glob.glob(os.path.expanduser("~/rafiq-server/*.db")):
    try:
        conn = sqlite3.connect("file:%s?mode=ro" % path, uri=True)
        tables = [row[0] for row in conn.execute(
            "SELECT name FROM sqlite_master WHERE type='table' AND name LIKE '%message%'")]
        for table in tables:
            cols = [row[1] for row in conn.execute("PRAGMA table_info(%s)" % table)]
            pick = ", ".join(c for c in ("room", "sender", "created_at", "deleted_at") if c in cols)
            if not pick:
                continue
            order = "created_at" if "created_at" in cols else cols[0]
            rows = conn.execute("SELECT %s FROM %s ORDER BY %s DESC LIMIT 5"
                                % (pick, table, order)).fetchall()
            print(os.path.basename(path), table, "cols:", pick)
            for row in rows:
                print("   ", row)
        conn.close()
    except Exception as error:
        print(os.path.basename(path), "err:", error)
PY
echo "MAINT12_DONE"
