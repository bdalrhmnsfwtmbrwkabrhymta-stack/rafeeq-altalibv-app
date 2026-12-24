#!/bin/bash
# setup-maint v14: check the real chat.db for the videos table
set -u
python3 - <<'PY'
import os, sqlite3
path = os.path.expanduser("~/rafiq-server/data/chat.db")
print("db:", path, "exists:", os.path.exists(path), "size:", os.path.getsize(path) if os.path.exists(path) else 0)
conn = sqlite3.connect("file:%s?mode=ro" % path, uri=True)
row = conn.execute("SELECT name FROM sqlite_master WHERE type='table' AND name='videos'").fetchone()
if row:
    cols = [r[1] for r in conn.execute("PRAGMA table_info(videos)")]
    count = conn.execute("SELECT COUNT(*) FROM videos").fetchone()[0]
    idx = [r[0] for r in conn.execute(
        "SELECT name FROM sqlite_master WHERE type='index' AND tbl_name='videos'")]
    print("videos table OK, rows =", count)
    print("columns:", ", ".join(cols))
    print("indexes:", ", ".join(idx))
else:
    print("NO videos table")
conn.close()
PY
echo "MAINT14_DONE"
