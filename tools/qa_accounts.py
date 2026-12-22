#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""qa_accounts.py — يعمل حسابين اختبار (إيميل/كلمة سر) ويطبعهم كـshell exports.

مستخدم في مهمة QA على المحاكي عشان qa_matrix.py يلاقي --email-a/--pass-a و--email-b/--pass-b.
بيستخدم نفس مزوّد التطبيق (Identity Toolkit) بنفس مفتاح الـAPI اللي في الكود.
"""

import json
import random
import string
import urllib.error
import urllib.request

KEY = "AIzaSyCDqhTdK6s-9xLDBfiGAkKrjJJZ3xfqIiY"


def sign_up(email, password):
    body = {"email": email, "password": password, "returnSecureToken": True}
    req = urllib.request.Request(
        "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=" + KEY,
        data=json.dumps(body).encode(),
        headers={"Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(req, timeout=45) as r:
            return json.loads(r.read().decode() or "{}")
    except urllib.error.HTTPError as e:
        return json.loads(e.read().decode() or "{}")


def main():
    rnd = "".join(random.choice(string.ascii_lowercase + string.digits) for _ in range(6))
    pwd = "Qa" + rnd + "2026x"
    out = {}
    for tag in ("a", "b"):
        email = "qa-%s-%s@example.com" % (tag, rnd)
        res = sign_up(email, pwd)
        if not res.get("idToken"):
            print("echo 'فشل إنشاء حساب %s: %s'" % (email, str(res)[:120]))
        out[tag] = email
    print("export QA_EMAIL_A='%s'" % out["a"])
    print("export QA_PASS_A='%s'" % pwd)
    print("export QA_EMAIL_B='%s'" % out["b"])
    print("export QA_PASS_B='%s'" % pwd)


if __name__ == "__main__":
    main()
