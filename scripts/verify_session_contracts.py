"""Validate login session boundaries using an opt-in disposable loopback DEV fixture."""
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from http.cookies import SimpleCookie
import json
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from refinement_fixtures import BASE, Client, sql


def login():
    body, headers = Client().call("/auth/login", "POST", {"username":"dev-buyer","password":"DevBuyer-2026!"},
                                  session=True,with_headers=True)
    assert body["account"]["role"]=="CUSTOMER"
    assert headers["Cache-Control"]=="no-store"
    return body["accessToken"],cookie(headers),body["account"]["id"]


def cookie(headers):
    refresh=SimpleCookie(headers["Set-Cookie"])["dm_refresh"]
    assert refresh["httponly"] and refresh["samesite"].lower()=="strict" and refresh["path"]=="/api/v1/auth"
    return refresh.value


def from_cookie(raw):
    return {"Cookie":"dm_refresh="+raw}


def access(token,status):
    return Client().call("/account",status=status,headers={"Authorization":"Bearer "+token})


first, old, user=login()
other, other_cookie, _=login()
rotated, headers=Client().call("/auth/refresh","POST",headers=from_cookie(old),session=True,with_headers=True)
new=cookie(headers)
assert new!=old and rotated["account"]["id"]==user
Client().call("/auth/refresh","POST",headers=from_cookie(old),status=401,session=True)
Client().call("/auth/refresh","POST",headers=from_cookie(new),status=401,session=True)
access(first,401);access(rotated["accessToken"],401);access(other,200)
assert sql("user","SELECT t.status,f.status FROM refresh_token t JOIN refresh_token_family f ON f.id=t.family_id WHERE t.token_hash=%s",
           (sha256(old.encode()).digest(),))==((1,1),)
_, headers=Client().call("/auth/logout","POST",headers=from_cookie(other_cookie)|{"Authorization":"Bearer "+other},
                        status=204,session=True,with_headers=True)
assert SimpleCookie(headers["Set-Cookie"])["dm_refresh"]["max-age"]=="0"
access(other,401)
print("PASS refresh rotation, reused-session family revocation, independent login isolation and logout cookie removal")

original, competing, _=login()
race_headers=from_cookie(competing)|{"X-DevMall-Session":"1","Accept":"application/json"}
def refresh(_):
    try: response=urlopen(Request(BASE+"/api/v1/auth/refresh",headers=race_headers,method="POST"),timeout=12)
    except HTTPError as error: response=error
    with response:
        data=json.load(response)
        return response.status,data.get("accessToken")

with ThreadPoolExecutor(max_workers=24) as pool: results=list(pool.map(refresh,range(1000)))
counts=Counter(code for code,_ in results)
assert set(counts)=={200,401,429} and counts[200]==1,counts
winner=next(token for code,token in results if code==200)
access(original,401);access(winner,401)
assert sql("user","SELECT COUNT(*),SUM(f.status=1) FROM refresh_token t JOIN refresh_token_family f ON t.family_id=f.id "
           "WHERE t.family_id=(SELECT family_id FROM refresh_token WHERE token_hash=%s)",(sha256(competing.encode()).digest(),))==((2,2),)
print(f"PASS {sum(counts.values())} concurrent-worker refresh submissions: one rotation, family revoked; HTTP counts={dict(counts)}")
