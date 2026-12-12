"""Shared transport for the isolated self-operated DEV verification."""
import http.cookiejar
import json
import os
import re
import time
import uuid
from urllib.error import HTTPError
from urllib.request import Request, build_opener, HTTPCookieProcessor

BASE=os.environ.get("DEVMALL_REFINEMENT_BASE","http://127.0.0.1:18082")
if not re.fullmatch(r"http://(?:127\.0\.0\.1|localhost):[1-9]\d{1,4}",BASE):
    raise SystemExit("Verification requires an isolated loopback API.")
PREFIX=os.environ.get("DEVMALL_DB_PREFIX")
if os.environ.get("DEVMALL_REFINEMENT_ALLOW_WRITES")!="1" or PREFIX not in {"refdev","catqd26","stqd26","pubqd26"}:
    raise SystemExit("Verification writes only to the isolated refdev or catalog-QA schemas.")

def mysql(domain):
    import pymysql

    if domain not in {"user","product","cart","order","stock","payment","message","ai"}: raise ValueError(domain)
    return pymysql.connect(host="127.0.0.1",port=int(os.environ["DEVMALL_DB_PORT"]),
        user=f"{PREFIX}_{domain}_app",password=os.environ[f"DEVMALL_{domain.upper()}_APP_PASSWORD"],
        database=f"{PREFIX}_{domain}",charset="utf8mb4",autocommit=True)

def sql(domain,statement,args=()):
    with mysql(domain) as db, db.cursor() as c:
        n=c.execute(statement,args)
        return c.fetchall() if c.description else n

class Client:
    def __init__(self):
        self.opener=build_opener(HTTPCookieProcessor(http.cookiejar.CookieJar()))
        self.token=""
    def call(self,path,method="GET",body=None,status=200,headers=None,session=False,with_headers=False,return_bytes=False):
        all_headers={"Accept":"application/json"}
        if self.token: all_headers["Authorization"]="Bearer "+self.token
        if session: all_headers["X-DevMall-Session"]="1"
        if headers: all_headers.update(headers)
        data=None
        if body is not None:
            all_headers["Content-Type"]="application/json"
            data=json.dumps(body).encode("utf-8")
        req=Request(BASE+"/api/v1"+path,headers=all_headers,data=data,method=method)
        try: res=self.opener.open(req,timeout=12)
        except HTTPError as failure: res=failure
        with res:
            raw=res.read()
            value=raw if return_bytes else json.loads(raw) if raw else None
            assert res.status==status,(method,path,res.status,status,value if res.status>=400 else None)
            return (value,res.headers) if with_headers else value
    def login(self,user,pw):
        self.token=""
        data=self.call("/auth/login","POST",{"username":user,"password":pw},session=True)
        self.token=data["accessToken"]
        return data["account"]
    def fresh(self):
        name="ref-"+uuid.uuid4().hex[:14]
        password="Local-Dev-Pass123!"
        self.call("/auth/register","POST",{"username":name,"nickname":"验证顾客","password":password},status=202,session=True)
        return self.login(name,password)

def idem():
    key=uuid.uuid4().hex
    return {"Idempotency-Key":key,"X-Request-Nonce":key,"X-Request-Time":str(time.time_ns()//1000000)}
