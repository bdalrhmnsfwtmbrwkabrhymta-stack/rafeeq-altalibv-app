#!/bin/bash
# setup-maint v11: confirm the setup code survived the endpoint tests
set -u
python3 - <<'PY'
import json, os
cfg = json.load(open(os.path.expanduser("~/rafiq-server/config.json"), encoding="utf-8"))
code = str(cfg.get("admin_setup_code") or "")
print("admin_phone       =", cfg.get("admin_phone"))
print("admin_uid         =", cfg.get("admin_uid"))
print("admin_setup_used  =", cfg.get("admin_setup_used"))
print("setup_code_intact =", code == "VWM39Z0RUKRO9FWQ")
print("secret_hash_set   =", bool(cfg.get("admin_secret_hash")))
PY
echo "MAINT11_DONE"
