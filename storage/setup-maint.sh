#!/bin/bash
# setup-maint v16: admin login state + last 15 minutes of admin requests
set -u
echo "===== config (no secrets) ====="
python3 - <<'PY'
import json, os
cfg = json.load(open(os.path.expanduser("~/rafiq-server/config.json"), encoding="utf-8"))
print("admin_phone      =", cfg.get("admin_phone"))
print("admin_uid        =", cfg.get("admin_uid"))
print("admin_setup_used =", cfg.get("admin_setup_used"))
print("setup_code_len   =", len(str(cfg.get("admin_setup_code") or "")))
print("secret_hash_set  =", bool(cfg.get("admin_secret_hash")))
print("secret_salt_set  =", bool(cfg.get("admin_secret_salt")))
print("secret_iter      =", cfg.get("admin_secret_iter"))
PY
echo "===== admin requests in the journal (last 15 min) ====="
sudo -n journalctl -u mutaalim-storage --since "15 minutes ago" --no-pager 2>/dev/null | grep -iE "admin/(login|set-secret)|POST /admin" | tail -40
echo "===== any 401/403/500 lines ====="
sudo -n journalctl -u mutaalim-storage --since "15 minutes ago" --no-pager 2>/dev/null | grep -iE " 401 | 403 | 500 |admin" | tail -30
echo "MAINT16_DONE"
