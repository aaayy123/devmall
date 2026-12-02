"""1,000 parallel submissions per scenario against isolated DEV HTTP."""
import json
import http.cookiejar
import os
import re
import time
import threading
import uuid
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from urllib.error import HTTPError
from urllib.request import Request, build_opener, HTTPCookieProcessor, urlopen

base=os.environ.get("DEVMALL_TEST_BASE","http://127.0.0.1:18080")
if not re.fullmatch(r"http://(?:127\.0\.0\.1|localhost):[1-9]\d{1,4}",base) or os.environ.get("DEVMALL_SMOKE_ALLOW_WRITES")!="1":
    raise SystemExit("Use isolated DEV and opt into writes")
base+="/api/v1"
token=""

def send(path,method="GET",body=None,extras=None):
    h={"Accept":"application/json"}
    if token: h["Authorization"]="Bearer "+token
    if body is not None: h["Content-Type"]="application/json"
    if extras: h.update(extras)
    req=Request(base+path,method=method,headers=h,data=json.dumps(body).encode() if body is not None else None)
    try:
        outcome=urlopen(req,timeout=20)
    except HTTPError as err:
        outcome=err
    with outcome:
        raw=outcome.read()
        return outcome.status,json.loads(raw) if raw else None

def wave(task):
    start=threading.Event()
    def job(i):
        start.wait()
        return task(i)
    with ThreadPoolExecutor(max_workers=24) as pool:
        futures=[pool.submit(job,i) for i in range(1000)]
        start.set()
        return [f.result() for f in futures]

user="race-"+uuid.uuid4().hex[:12]
secret="DEV-Race-Pass-132!"
auth={"X-DevMall-Session":"1"}
assert send("/auth/register","POST",{"nickname":"并发顾客","username":user,"password":secret},auth)[0]==202
status,login=send("/auth/login","POST",{"username":user,"password":secret},auth)
assert status==200,status
token=login["accessToken"]
address=send("/addresses","POST",{"recipient":"并发顾客","phone":"15500000002","address":"测试市测试区模拟地址"})[1]
products=send("/catalog")[1]["products"]
sku=next(p["skuId"] for p in products if p["available"])
payload={"addressId":address["id"],"items":[{"skuId":sku,"quantity":1}],"removeFromCart":False}
key=uuid.uuid4().hex
headers={"Idempotency-Key":key,"X-Request-Nonce":key,"X-Request-Time":str(time.time_ns()//1_000_000)}
responses=wave(lambda _:send("/orders","POST",payload,headers))
counts=Counter(status for status,_ in responses)
ids={value["id"] for status,value in responses if status==200}
assert len(ids)==1 and set(counts)<={200,429,503},counts
order=next(iter(ids))
assert [row["id"] for row in send("/orders")[1]]==[order]
print(f"PASS 1000 checkout submissions: one order, HTTP status counts={dict(sorted(counts.items()))}",flush=True)

responses=wave(lambda i:send(f"/orders/{order}/"+("pay" if i%2 else "cancel"),"POST"))
counts=Counter(status for status,_ in responses)
state=send(f"/orders/{order}")[1]["status"]
assert state in (20,60) and set(counts)<={200,409,429,503},(state,counts)
assert {value["status"] for status,value in responses if status==200}=={state}
print(f"PASS 1000 pay/cancel submissions: one terminal branch {state}, HTTP status counts={dict(sorted(counts.items()))}",flush=True)
