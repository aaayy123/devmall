"""HTTP and MySQL contract checks; writes only to the isolated refdev fixture."""
import hashlib
import json
import secrets
import uuid

from refinement_fixtures import Client, sql

PASSWORD = "Local-Contact-Pass741!"
DUPLICATE_PASSWORD = "Local-Duplicate-258!"


def submit(client, fields, status=202):
    return client.call("/auth/register", "POST", {"nickname": "方式验证", "password": PASSWORD, **fields},
                       status=status, session=True)


def contact_login(client, key, value, password=PASSWORD, status=200):
    client.token = ""
    reply = client.call("/auth/login", "POST", {key: value, "password": password},
                       status=status, session=True)
    if status == 200:
        client.token = reply["accessToken"]
        return reply["account"]
    return reply


def stored_contacts(user_id):
    return sql("user", """
        SELECT username,email_cipher,email_lookup,phone_cipher,phone_lookup,key_version
        FROM user WHERE id=%s
        """, (int(user_id),))[0]


public, email_user, phone_user, admin = (Client() for _ in range(4))
options, headers = public.call("/auth/registration-options", with_headers=True)
assert options == {"channels": ["email", "phone"]} and "no-store" in headers["Cache-Control"]
for body in ({"email": "invalid@"}, {"phone": "+8612345678901"},
             {"email": "both@example.com", "phone": "13800138000"}):
    assert submit(public, body, 400)["code"] == "INVALID_REGISTER_IDENTIFIER"
print("PASS rejects invalid identifiers and simultaneous email/phone input")

stamp = uuid.uuid4().hex[:12]
email = f"Buyer+{stamp}@Example.com"
phone = f"139{secrets.randbelow(100_000_000):08}"
assert submit(public, {"email": email, "role": "SUPER_ADMIN"}, 400)["code"] == "INVALID_INPUT"
assert submit(public, {"email": f"  {email}  "}) is None
assert submit(public, {"email": email.lower(), "password": DUPLICATE_PASSWORD}) is None
assert submit(public, {"phone": "+86" + phone}) is None
assert contact_login(public, "email", email, DUPLICATE_PASSWORD, 401)["code"] == "INVALID_CREDENTIALS"
email_account = contact_login(email_user, "email", email.upper())
phone_account = contact_login(phone_user, "phone", phone)
assert email_account["role"] == phone_account["role"] == "CUSTOMER"
assert email_account["username"] is None and email_account["maskedEmail"] == "b***@example.com"
assert phone_account["username"] is None and phone_account["maskedPhone"] == f"{phone[:3]}****{phone[-4:]}"
assert email.lower() not in json.dumps(email_account).lower()
assert phone not in json.dumps(phone_account)
assert contact_login(phone_user, "phone", "+86"+phone)["id"] == phone_account["id"]
username, cipher, lookup, ph_cipher, ph_lookup, version = stored_contacts(email_account["id"])
assert email.lower() not in username and email.lower().encode() not in cipher and ph_cipher is ph_lookup is None
assert len(lookup) == 32 and lookup != hashlib.sha256(email.lower().encode()).digest() and version == "v1"
username, em_cipher, em_lookup, cipher, lookup, version = stored_contacts(phone_account["id"])
assert phone not in username and phone.encode() not in cipher and em_cipher is em_lookup is None
assert len(lookup) == 32 and lookup != hashlib.sha256(phone.encode()).digest() and version == "v1"
print("PASS both contact registrations, canonical login, duplicate privacy, encrypted storage and masked responses")

assert phone_user.call("/account", "PATCH", {"nickname":"资料验证完成"})["name"] == "资料验证完成"
email_user.call(f"/admin/users/{phone_account['id']}/staff-role", "PATCH", {"role":"SUPPORT"}, status=403)
assert admin.login("dev-admin","DevAdmin-2026!")["role"] == "SUPER_ADMIN"
listed = {item["id"]: item for item in admin.call("/admin/users")}
assert listed[email_account["id"]]["maskedEmail"] == "b***@example.com"
assert listed[phone_account["id"]]["maskedPhone"] == f"{phone[:3]}****{phone[-4:]}"
route = f"/admin/users/{email_account['id']}/staff-role"
admin.call(route, "PATCH", {"role": "SUPER_ADMIN"}, status=400)
admin.call(route, "PATCH", {"role": "SUPPORT"}, status=204)
email_user.call("/account", status=401)
assert contact_login(email_user,"email",email)["role"] == "SUPPORT"
email_user.call("/support/chat")
email_user.call("/operations/products", status=403)
admin.call(route,"PATCH",{"role":"CUSTOMER"},status=204)
assert contact_login(email_user,"email",email)["role"] == "CUSTOMER"
print("PASS seeded admin, protected role boundaries, role assignment, session revocation and new routing privileges")
