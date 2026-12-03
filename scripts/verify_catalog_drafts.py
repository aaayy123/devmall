"""Verify draft persistence, role boundaries and concurrent replay in a guarded DEV fixture."""
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
import json
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import uuid4

from refinement_fixtures import BASE, Client, idem, sql

path="/operations/products/drafts"
buyer, support, operator, admin=Client(),Client(),Client(),Client()
buyer.login("dev-buyer","DevBuyer-2026!")
support.login("dev-support","DevSupport-2026!")
staff=operator.login("dev-operator","DevOperator-2026!")
admin.login("dev-admin","DevAdmin-2026!")
marker="草稿QA-"+uuid4().hex[:12]
body={"categoryId":"820000000000001022","name":marker,"summary":"仅草稿 ✨ ' 及符号","spec":"标准","saleCents":1234,"listCents":1500}
Client().call(path,"POST",body,headers=idem(),status=401)
for client in (buyer,support): client.call(path,"POST",body,headers=idem(),status=403)
operator.call(path,"POST",body|{"shopId":"820000000000000001","actorId":"1"},headers=idem(),status=400)
for edge in ({"name":"\u00a0\u200b"},{"name":"a"*129},{"saleCents":-1},{"saleCents":1.25},{"saleCents":2**63},
             {"listCents":100},{"categoryId":"0"}):
    operator.call(path,"POST",body|edge,headers=idem(),status=400)
operator.call(path,"POST",body,headers=idem()|{"X-Request-Time":"1"},status=400)
assert operator.call(path,"POST",body|{"categoryId":"820000000000001002"},headers=idem(),status=400)["code"]=="INVALID_DRAFT_CATEGORY"
assert sql("product","SELECT COUNT(*) FROM product WHERE name=%s",(marker,))==((0,),)
key=idem()
created=operator.call(path,"POST",body,headers=key)
assert operator.call(path,"POST",body,headers=idem()|{"Idempotency-Key":key["Idempotency-Key"]})==created
assert operator.call(path,"POST",body|{"listCents":1501},headers=key,status=409)["code"]=="DRAFT_REQUEST_CONFLICT"
assert operator.call(path,"POST",body,headers=idem()|{"X-Request-Nonce":key["X-Request-Nonce"]},status=409)["code"]=="DRAFT_REQUEST_CONFLICT"
pid,sku=int(created["productId"]),int(created["skuId"])
assert sql("product","SELECT p.status,s.status,p.summary FROM product p JOIN product_sku s ON s.product_id=p.id WHERE p.id=%s AND s.id=%s",(pid,sku))==((0,0,body["summary"]),)
assert sql("product","SELECT shop_id,actor_id FROM catalog_draft_command WHERE product_id=%s",(pid,))==((820000000000000002,int(staff["id"])),)
assert sql("stock","SELECT COUNT(*) FROM stock WHERE sku_id=%s",(sku,))==((0,),)
listed=operator.call("/operations/products")
assert listed and listed[0]["id"]==str(pid) and listed[0]["status"]==0,"The newest draft must remain visible ahead of seeded products"
admin_draft=admin.call("/operations/products/drafts","POST",body|{"name":marker+" 管理员"},headers=key)
operator.call(f"/operations/products/{pid}/visibility","PATCH",{"visible":True},status=404)
Client().call(f"/catalog/products/{pid}",status=404)
buyer.call(f"/cart/items/{sku}","POST",status=409)
print("PASS roles, input boundaries, scoped audit, exact replay, no stock write and no public access or publication")

def inventory(product, sku=None):
    return f"/operations/products/{product}/draft-inventory"+(f"/{sku}" if sku else "")

initial=inventory(pid,sku)
first_publish=f"/operations/products/{pid}/publish"
publish_key=idem()
Client().call(first_publish,"POST",headers=publish_key,status=401)
for client in (buyer,support): client.call(first_publish,"POST",headers=publish_key,status=403)
operator.call("/operations/products/820000000000002001/publish","POST",headers=idem(),status=404)
operator.call(first_publish,"POST",headers=publish_key|{"X-Request-Time":"1"},status=400)
assert operator.call(first_publish,"POST",headers=publish_key,status=409)["code"]=="DRAFT_STOCK_REQUIRED"
assert sql("product","SELECT COUNT(*) FROM catalog_publication WHERE product_id=%s",(pid,))==((0,),)
assert operator.call(inventory(pid))==[{"id":str(sku),"spec":"标准","initialQuantity":None}]
Client().call(initial,"POST",{"quantity":6},headers=idem(),status=401)
for client in (buyer,support):
    client.call(inventory(pid),status=403)
    client.call(initial,"POST",{"quantity":6},headers=idem(),status=403)
operator.call(inventory("820000000000002003"),status=404)
operator.call(inventory(pid,admin_draft["skuId"]),"POST",{"quantity":6},headers=idem(),status=404)
for invalid in (None,0,-1,1.5,100_001,2**63):
    operator.call(initial,"POST",{"quantity":invalid},headers=idem(),status=400)
operator.call(initial,"POST",{"quantity":6,"actorId":"21"},headers=idem(),status=400)
operator.call(initial,"POST",{"quantity":6},headers=idem()|{"X-Request-Time":"1"},status=400)
stock_key=idem()
receipt=operator.call(initial,"POST",{"quantity":6},headers=stock_key)
assert receipt=={"productId":str(pid),"skuId":str(sku),"initialQuantity":6}
assert operator.call(initial,"POST",{"quantity":6},headers=stock_key)==receipt
assert operator.call(initial,"POST",{"quantity":7},headers=stock_key,status=409)["code"]=="INITIAL_STOCK_CONFLICT"
admin.call(initial,"POST",{"quantity":6},headers=stock_key,status=409)
assert operator.call(inventory(pid))[0]["initialQuantity"]==6
assert sql("stock","SELECT capacity_qty,available_qty,reserved_qty,sold_qty FROM stock WHERE sku_id=%s",(sku,))==((6,6,0,0),)
assert sql("stock","SELECT actor_id,initial_qty FROM stock_initialization WHERE sku_id=%s",(sku,))==((int(staff["id"]),6),)
Client().call(f"/catalog/products/{pid}",status=404)
buyer.call(f"/cart/items/{sku}","POST",status=409)
print("PASS draft stock scoped permissions, quantity boundaries, persisted balance and audit, changed request rejected; stays hidden")

published=operator.call(first_publish,"POST",headers=publish_key)
assert published=={"productId":str(pid),"activatedSkus":1}
assert operator.call(first_publish,"POST",headers=publish_key)==published
operator.call("/operations/products?status=3",status=400)
assert any(r["id"]==str(pid) and r["status"]==1 for r in operator.call("/operations/products?status=1"))
admin.call(first_publish,"POST",headers=publish_key,status=409)
assert sql("product","SELECT shop_id,actor_id,sku_count FROM catalog_publication WHERE product_id=%s",(pid,))==((820000000000000002,int(staff["id"]),1),)
assert sql("product","SELECT p.status,s.status,p.display_price FROM product p JOIN product_sku s ON s.product_id=p.id WHERE p.id=%s AND s.id=%s",(pid,sku))==((1,1,1234),)
assert Client().call(f"/catalog/products/{pid}")[0]["available"]
buyer.call(f"/cart/items/{sku}","POST")
address=buyer.call("/addresses","POST",{"recipient":"发布验证","phone":"15500000026","address":"发布验收街六号"})
new_order=buyer.call("/orders","POST",{"addressId":address["id"],"items":[{"skuId":str(sku),"quantity":1}],"removeFromCart":False},headers=idem())
assert new_order["status"]==10 and new_order["totalCents"]==1234
assert sql("stock","SELECT available_qty,reserved_qty FROM stock WHERE sku_id=%s",(sku,))==((5,1),)
before=f"/operations/products/{pid}/visibility"
operator.call(before,"PATCH",{"visible":False},status=204)
assert operator.call(first_publish,"POST",headers=publish_key)==published
Client().call(f"/catalog/products/{pid}",status=404)
old=buyer.call("/orders/"+new_order["id"])
assert old["totalCents"]==1234 and old["items"][0]["name"]==marker
assert buyer.call("/orders/"+new_order["id"]+"/cancel","POST")["status"]==60
assert sql("stock","SELECT available_qty,reserved_qty FROM stock WHERE sku_id=%s",(sku,))==((6,0),)
buyer.call(f"/cart/items/{sku}","DELETE")
print("PASS publication requires stock and scoped role; storefront/catalog, checkout snapshot, downlisting replay and stock release verified")

# Exercise a clean key and independent connections; existing rate limits still apply.
race_key=idem(); race_body=body|{"name":marker+" 并发"}
headers=race_key|{"Authorization":"Bearer "+admin.token,"Content-Type":"application/json"}
payload=json.dumps(race_body).encode("utf-8")
def submit(_):
    try: response=urlopen(Request(BASE+"/api/v1"+path,data=payload,headers=headers,method="POST"),timeout=12)
    except HTTPError as error: response=error
    with response:
        row=json.load(response)
        return response.status,row.get("productId")

with ThreadPoolExecutor(max_workers=24) as pool: results=list(pool.map(submit,range(1000)))
counts=Counter(code for code,_ in results)
assert set(counts)<={200,429} and counts[200]>=2 and counts[429]>0,counts
assert len({product for code,product in results if code==200})==1
assert sql("product","SELECT COUNT(*) FROM product WHERE name=%s",(race_body["name"],))==((1,),)
assert sql("product","SELECT COUNT(*) FROM catalog_draft_command d JOIN product p ON p.id=d.product_id JOIN product_sku s ON s.id=d.sku_id WHERE p.name=%s",(race_body["name"],))==((1,),)
print(f"PASS {sum(counts.values())} concurrent-worker submissions: one product, SKU and audit; HTTP counts={dict(counts)}")

admin_pid,admin_sku=admin_draft["productId"],admin_draft["skuId"]
path=inventory(admin_pid,admin_sku)
payload=json.dumps({"quantity":100_000}).encode("utf-8")
headers=idem()|{"Authorization":"Bearer "+admin.token,"Content-Type":"application/json"}
def reserve_initial_stock(_):
    try: response=urlopen(Request(BASE+"/api/v1"+path,data=payload,headers=headers,method="POST"),timeout=12)
    except HTTPError as error: response=error
    with response:
        row=json.load(response)
        return response.status,row.get("initialQuantity")

with ThreadPoolExecutor(max_workers=24) as pool: results=list(pool.map(reserve_initial_stock,range(1000)))
counts=Counter(code for code,_ in results)
assert set(counts)=={200,429} and counts[200]>=2,counts
assert {amount for code,amount in results if code==200}=={100_000}
assert sql("stock","SELECT capacity_qty,available_qty FROM stock WHERE sku_id=%s",(int(admin_sku),))==((100_000,100_000),)
assert sql("stock","SELECT COUNT(*) FROM stock_initialization WHERE sku_id=%s",(int(admin_sku),))==((1,),)
print(f"PASS {sum(counts.values())} concurrent-worker init requests: exactly one stock balance/audit, HTTP counts={dict(counts)}")

path=f"/operations/products/{admin_pid}/publish"
headers=idem()|{"Authorization":"Bearer "+admin.token,"Accept":"application/json"}
def publish(_):
    try: response=urlopen(Request(BASE+"/api/v1"+path,headers=headers,method="POST"),timeout=12)
    except HTTPError as error: response=error
    with response:
        row=json.load(response)
        return response.status,row.get("productId")

with ThreadPoolExecutor(max_workers=24) as pool: results=list(pool.map(publish,range(1000)))
counts=Counter(code for code,_ in results)
assert set(counts)=={200,429} and counts[200]>=2,counts
assert {p for code,p in results if code==200}=={admin_pid}
assert sql("product","SELECT COUNT(*) FROM catalog_publication WHERE product_id=%s",(int(admin_pid),))==((1,),)
assert sql("product","SELECT p.status,s.status,p.version,s.version FROM product p JOIN product_sku s ON s.product_id=p.id WHERE p.id=%s AND s.id=%s",(int(admin_pid),int(admin_sku)))==((1,1,1,1),)
assert sql("stock","SELECT available_qty FROM stock WHERE sku_id=%s",(int(admin_sku),))==((100_000,),)
print(f"PASS {sum(counts.values())} concurrent-worker publish requests: one audited state change; HTTP counts={dict(counts)}")
