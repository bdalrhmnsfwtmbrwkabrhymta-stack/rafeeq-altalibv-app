#!/usr/bin/env python3
"""نشر قواعد Firestore من اللابتوب بمفتاح الـservice account — من غير firebase CLI.

بيستخدم نفس المفتاح اللي setup-fcm.sh بيحطه (~/rafiq-server/fcm-service-account.json).
الملف اللي بيتنشر: ~/rafiq-server/firestore.rules (بينزّل مع install.sh).
    python3 deploy_rules.py            # ينشر
    python3 deploy_rules.py --check    # يعرض بس اللي هيتنشر من غير ما يبعت
"""

import argparse
import json
import os
import sys
import urllib.request

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import push  # noqa: E402

RULES_PATH = os.environ.get("RAFIQ_RULES") or os.path.expanduser("~/rafiq-server/firestore.rules")
API = "https://firebaserules.googleapis.com/v1"


def _request(url, token, method="GET", payload=None):
    data = json.dumps(payload).encode() if payload is not None else None
    request = urllib.request.Request(
        url,
        data=data,
        method=method,
        headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"},
    )
    with urllib.request.urlopen(request, timeout=60) as response:
        body = response.read().decode()
    return json.loads(body) if body.strip() else {}


def deploy(rules_text, token):
    project = push.service_account()["project_id"]
    ruleset = _request(
        "%s/projects/%s/rulesets" % (API, project),
        token,
        method="POST",
        payload={"source": {"files": [{"name": "firestore.rules", "content": rules_text}]}},
    )
    ruleset_name = ruleset["name"]
    release_name = "projects/%s/releases/cloud.firestore/%s" % (project, push.DB_ID)
    releases = _request("%s/projects/%s/releases" % (API, project), token).get("releases", [])
    existing = next((r for r in releases if r.get("name") == release_name), None)
    if existing:
        _request(
            "%s/%s" % (API, release_name),
            token,
            method="PATCH",
            payload={"release": {"name": release_name, "rulesetName": ruleset_name}},
        )
        action = "اتحدّثت"
    else:
        _request(
            "%s/projects/%s/releases" % (API, project),
            token,
            method="POST",
            payload={"name": release_name, "rulesetName": ruleset_name},
        )
        action = "اتعملت"
    return ruleset_name, release_name, action


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    if not os.path.exists(RULES_PATH):
        print("مفيش ملف قواعد في %s — نزّله بـ install.sh أو حطه بنفسك." % RULES_PATH)
        return 1
    with open(RULES_PATH, encoding="utf-8") as handle:
        rules_text = handle.read()
    print("القواعد: %d حرف، فيها push_tokens: %s"
          % (len(rules_text), "أيوه" if "push_tokens" in rules_text else "لأ"))
    if args.check:
        return 0
    token = push.access_token(force=True)
    ruleset_name, release_name, action = deploy(rules_text, token)
    print("ruleset: %s" % ruleset_name)
    print("release: %s — %s" % (release_name, action))
    print("OK — القواعد اتنشرت")
    return 0


if __name__ == "__main__":
    sys.exit(main())
