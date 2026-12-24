#!/bin/bash
# setup-maint v10: verify the admin config keys (no secrets printed)
set -u
python3 - <<'PY'
import json, os
path = os.path.expanduser("~/rafiq-server/config.json")
with open(path, encoding="utf-8") as handle:
    cfg = json.load(handle)
code = str(cfg.get("admin_setup_code") or "")
print("admin_phone      =", cfg.get("admin_phone"))
print("admin_uid        =", cfg.get("admin_uid"))
print("admin_setup_used =", cfg.get("admin_setup_used"))
print("setup_code_len   =", len(code), "| matches_expected =", code == "VWM39Z0RUKRO9FWQ")
print("secret_hash_set  =", bool(cfg.get("admin_secret_hash")))
print("admin_uids       =", cfg.get("admin_uids"))
PY
echo "MAINT10_DONE"
