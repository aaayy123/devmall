"""Exercise the operator catalog page on a disposable MySQL DEV fixture."""
from urllib.parse import urlencode

from refinement_fixtures import Client, mysql

ROOT=820000000000000002
FOREIGN=820000000000000001
SAMPLE=911900000000002000
LABEL="运营分页 O'Reilly 🍵"
ENDPOINT="/operations/products/page"
operator, buyer, support=Client(), Client(), Client()
operator.login("dev-operator","DevOperator-2026!")
buyer.login("dev-buyer","DevBuyer-2026!")
support.login("dev-support","DevSupport-2026!")
Client().call(ENDPOINT,status=401)
buyer.call(ENDPOINT,status=403)
support.call(ENDPOINT,status=403)
with mysql("product") as db, db.cursor() as cur:
    sql="""INSERT INTO product(id,shop_id,category_id,name,summary,display_price,status,published_at)
           VALUES(%s,%s,820000000000001022,%s,'分页验证',120,2,UTC_TIMESTAMP(3)-INTERVAL 60 DAY)
           ON DUPLICATE KEY UPDATE id=id"""
    cur.executemany(sql,[(SAMPLE+i,ROOT,f"{LABEL} {i:03d}") for i in range(105)]+[(SAMPLE+105,FOREIGN,f"{LABEL} 外店")])

def get(**query):
    return operator.call(ENDPOINT+"?"+urlencode({"keyword":LABEL,"status":2}|query))

page=get(page=0,size=0)
assert page["page"]==1 and page["size"]==24 and page["total"]==105
assert len(page["list"])==24 and page["list"][0]["id"]==str(SAMPLE+104)
assert get(size=900)["size"]==50
assert get(page=22)["page"]==5 and len(get(page=22)["list"])==9
seen=[p["id"] for page_num in range(1,6) for p in get(page=page_num)["list"]]
assert seen==[str(SAMPLE+i) for i in range(104,-1,-1)]
assert get(status=1)["list"]==[] and get(status=1)["total"]==0
assert get(keyword="无匹配名 🧺")["list"]==[]
for filters in ({"page":2147483647,"size":50},{"status":9},{"keyword":"l"*81}):
    assert operator.call(ENDPOINT+"?"+urlencode(filters),status=400)["code"]=="INVALID_PAGE"
print("PASS operations catalog access, 105 stable rows across five pages, name/status filtering and bounded pagination")
