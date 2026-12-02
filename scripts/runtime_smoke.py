"""Run only against an isolated DEV instance with demo checkout enabled."""
import http.cookiejar
import json
import os
import re
import time
import uuid
from urllib.error import HTTPError
from urllib.request import Request, build_opener, HTTPCookieProcessor

BASE = os.environ.get("DEVMALL_TEST_BASE","http://127.0.0.1:18080")
if not re.fullmatch(r"http://(?:localhost|127\.0\.0\.1):[1-9]\d{1,4}",BASE) or os.environ.get("DEVMALL_SMOKE_ALLOW_WRITES") != "1":
    raise SystemExit("Use only an isolated localhost DEV runtime and set DEVMALL_SMOKE_ALLOW_WRITES=1")

class Browser:
    def __init__(self):
        self.jar=http.cookiejar.CookieJar()
        self.client=build_opener(HTTPCookieProcessor(self.jar))
        self.token=""
    def request(self, path, method="GET", body=None, status=200, extras=None, session=False):
        headers={"Accept":"application/json"}
        if self.token: headers["Authorization"]="Bearer "+self.token
        if session: headers["X-DevMall-Session"]="1"
        if body is not None: headers["Content-Type"]="application/json"
        if extras: headers.update(extras)
        data=json.dumps(body).encode() if body is not None else None
        req=Request(BASE+"/api/v1"+path,data=data,method=method,headers=headers)
        try:
            result=self.client.open(req,timeout=10)
        except HTTPError as e:
            result=e
        with result:
            code=result.getcode()
            raw=result.read()
            value=json.loads(raw) if raw else None
            if code!=status: raise AssertionError((method,path,code,status,value and value.get("code") if isinstance(value,dict) else "unexpected response"))
            return value
    def login(self, username, password):
        self.token=""
        details=self.request("/auth/login","POST",{"username":username,"password":password},session=True)
        self.token=details["accessToken"]
        return details["account"]
    def cookie(self):
        return next((c.value for c in self.jar if c.name=="dm_refresh"),None)

def idem():
    key=uuid.uuid4().hex
    return {"Idempotency-Key":key,"X-Request-Nonce":key,"X-Request-Time":str(time.time_ns()//1_000_000)}

guest,buyer,merchant,admin,other = [Browser() for _ in range(5)]
assert guest.request("/health")=={"status":"UP"}
catalog=guest.request("/catalog")
assert len(catalog["products"])>=6 and len(catalog["banners"])==3 and len(catalog["shops"])>=2
guest.request("/cart",status=401)
guest.request("/auth/login","POST",{"username":"dev-buyer","password":"incorrect"},status=403)
a=guest.request("/auth/login","POST",{"username":"not-present","password":"incorrect"},session=True,status=401)
b=guest.request("/auth/login","POST",{"username":"dev-buyer","password":"incorrect"},session=True,status=401)
assert a==b
assert buyer.login("dev-buyer","DevBuyer-2026!")["role"]=="CUSTOMER"
assert merchant.login("dev-merchant","DevMerchant-2026!")["role"]=="MERCHANT"
assert admin.login("dev-admin","DevAdmin-2026!")["role"]=="SUPER_ADMIN"
buyer.request("/admin/users",status=403)
assert len(admin.request("/admin/shops"))>=2
assert len(merchant.request("/merchant/products"))>=2
merchant.request("/cart",status=403)
print("PASS anonymous navigation contract, unified login errors and three-role authorization",flush=True)

name="tester-"+uuid.uuid4().hex[:12]
password="Local-Runtime-123!"
other.request("/auth/register","POST",{"nickname":"测试顾客","username":name,"password":password},status=202,session=True)
registered=other.login(name,password)
guest.request("/auth/register","POST",{"nickname":"测试顾客","username":name,"password":password},status=202,session=True)
p=next(p for p in catalog["products"] if p["available"])
sku,shop=p["skuId"],p["shopId"]
address=buyer.request("/addresses","POST",{"recipient":"测试收件","phone":"15500000000","address":"测试路测试门牌101号"})
assert address["phone"] != "15500000000" and "****" in address["phone"]
other.request("/addresses/"+address["id"],"DELETE",status=404)
for invalid in (0,-1,1.8,100,2147483648):
    buyer.request("/cart/items/"+sku,"PUT",{"quantity":invalid},status=400)
assert any(l["skuId"]==sku for l in buyer.request("/cart/items/"+sku,"POST"))
assert not any(l["skuId"]==sku for l in other.request("/cart"))
payload={"addressId":address["id"],"removeFromCart":False,"items":[{"skuId":sku,"quantity":1}]}
other.request("/orders","POST",payload,status=404,extras=idem())
headers=idem()
created=buyer.request("/orders","POST",payload,extras=headers)
assert created["phase"]==1 and created["status"]==10 and created["totalCents"]==p["priceCents"]
oid=created["id"]
assert buyer.request("/orders","POST",payload,extras=headers)["id"]==oid
buyer.request("/orders","POST",{**payload,"items":[{"skuId":sku,"quantity":2}]},status=409,extras=headers)
other.request("/orders/"+oid,status=404)
other.request("/orders/"+oid+"/pay","POST",status=404)
merchant.request("/merchant/orders/"+oid+"/ship","POST",status=409)
assert buyer.request("/orders/"+oid+"/pay","POST")["status"]==20
assert buyer.request("/orders/"+oid+"/pay","POST")["status"]==20
assert any(row["id"]==oid for row in merchant.request("/merchant/orders"))
assert merchant.request("/merchant/orders/"+oid+"/ship","POST")["status"]==30
assert buyer.request("/orders/"+oid+"/receive","POST")["status"]==50
assert any(row["id"]==oid for row in admin.request("/admin/orders"))
second=buyer.request("/orders","POST",payload,extras=idem())
assert buyer.request("/orders/"+second["id"]+"/cancel","POST")["status"]==60
assert buyer.request("/orders/"+second["id"]+"/cancel","POST")["status"]==60
buyer.request("/orders/"+second["id"]+"/pay","POST",status=409)
print("PASS cart and address isolation, idempotent checkout, sandbox payment, shipping, delivery and cancellation",flush=True)

subject="测试聊天 "+uuid.uuid4().hex
lines=buyer.request("/shop-chat/"+shop,"POST",{"text":subject,"productId":p["id"],"requestId":uuid.uuid4().hex})
assert lines[-1]["text"]==subject
assert other.request("/shop-chat/"+shop)==[]
threads=merchant.request("/merchant/chat")
thread=next(t for t in threads if any(m["text"]==subject for m in t["messages"]))
merchant.request("/merchant/chat/"+thread["id"],"POST",{"text":"已收到咨询","requestId":uuid.uuid4().hex})
assert buyer.request("/shop-chat/"+shop)[-1]["text"]=="已收到咨询"
buyer.request("/favorites/"+p["id"],"PUT",status=204)
assert p["id"] in buyer.request("/favorites")
notice=buyer.request("/notifications")[0]
other.request("/notifications/"+notice["id"]+"/read","PUT",status=404)
buyer.request("/notifications/"+notice["id"]+"/read","PUT",status=204)
print("PASS persisted customer/merchant chat, favorites and notification ownership",flush=True)

previous=other.cookie()
assert previous
new=other.request("/auth/refresh","POST",session=True)
assert other.cookie()!=previous
replay=Browser()
replay.request("/auth/refresh","POST",status=401,extras={"Cookie":"dm_refresh="+previous},session=True)
other.token=new["accessToken"]
other.request("/account",status=401)
other.login(name,password)
admin.request("/admin/users/"+registered["id"]+"/status","PATCH",{"enabled":False},status=204)
other.request("/account",status=401)
admin.request("/admin/users/"+registered["id"]+"/status","PATCH",{"enabled":True},status=204)
other.login(name,password)
other.request("/account/password","POST",{"currentPassword":password,"newPassword":"New-Local-Password123"},status=204,session=True)
other.request("/account",status=401)
other.login(name,"New-Local-Password123")
buyer.request("/auth/logout","POST",status=204,session=True)
buyer.request("/account",status=401)
print("PASS refresh rotation and reuse revocation, ban, password change and logout invalidate existing access",flush=True)
