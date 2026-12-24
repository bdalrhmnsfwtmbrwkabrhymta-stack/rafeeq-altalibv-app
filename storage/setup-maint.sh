#!/bin/bash
# setup-maint v9: set admin_phone / admin_setup_code / admin_uid, then restart
set -u
python3 - <<'PY'
import json, os
path = os.path.expanduser("~/rafiq-server/config.json")
with open(path, encoding="utf-8") as handle:
    cfg = json.load(handle)
print("admin_uids now:", cfg.get("admin_uids"))
print("existing admin keys:", {k: ("set" if cfg.get(k) else "empty")
                               for k in ("admin_phone", "admin_uid", "admin_secret_hash",
                                         "admin_setup_code", "admin_setup_used")})
uids = cfg.get("admin_uids") or []
uid = str(uids[0]) if len(uids) == 1 else "uid-admin-1"
cfg["admin_phone"] = "+201007730570"
cfg["admin_setup_code"] = "VWM39Z0RUKRO9FWQ"
cfg["admin_setup_used"] = False
cfg["admin_uid"] = uid
temp = path + ".tmp"
with open(temp, "w", encoding="utf-8") as handle:
    json.dump(cfg, handle, ensure_ascii=False, indent=2)
    handle.flush()
    os.fsync(handle.fileno())
os.replace(temp, path)
print("WROTE admin_phone=+201007730570 admin_uid=%s setup_used=False" % uid)
with open(path, encoding="utf-8") as handle:
    check = json.load(handle)
print("verify:", check.get("admin_phone"), check.get("admin_uid"),
      check.get("admin_setup_used"), len(check.get("admin_setup_code") or ""))
PY
echo "===== restart ====="
sudo -n systemctl restart mutaalim-storage; echo "restart_rc=$?"
echo "MAINT9_DONE"
