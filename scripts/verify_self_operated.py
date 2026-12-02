"""Public catalog scope, roles, cart merge, and result pagination over the old caps."""
from refinement_fixtures import Client,mysql,sql,idem
from urllib.parse import urlencode
import uuid
import time

CANONICAL=820000000000000002
OLD_SHOP=820000000000000001
SKU="820000000000003004"
guest,buyer,ops,support,admin,other=[Client() for _ in range(6)]
assert guest.call("/health")=={"status":"UP"}
assert {int(s["id"]) for s in guest.call("/catalog")["shops"]}=={CANONICAL}
guest.call("/catalog/products/820000000000002001",status=404)
guest.call("/cart",status=401)
actor=buyer.fresh()
viewer=other.fresh()
assert ops.login("dev-operator","DevOperator-2026!")["role"]=="OPERATOR"
assert support.login("dev-support","DevSupport-2026!")["role"]=="SUPPORT"
assert admin.login("dev-admin","DevAdmin-2026!")["role"]=="SUPER_ADMIN"
guest.call("/auth/login","POST",{"username":"dev-merchant","password":"DevMerchant-2026!"},status=401,session=True)
buyer.call("/operations/products",status=403)
support.call("/operations/products",status=403)
ops.call("/support/chat",status=403)
assert {int(p["shopId"]) for p in ops.call("/operations/products")}=={CANONICAL}
ops.call("/operations/products/820000000000002001/visibility","PATCH",{"visible":False},status=404)
print("PASS single-store scope; old external shop hidden; staff roles isolated")

merge={"key":uuid.uuid4().hex,"lines":[{"skuId":SKU,"quantity":3},{"skuId":"820000000000003001","quantity":1}]}
for _ in range(2):
    reply=buyer.call("/cart/merge","POST",merge)
    assert reply["unavailable"]==["820000000000003001"]
    assert next(l for l in reply["items"] if l["skuId"]==SKU)["quantity"]==3
buyer.call("/cart/merge","POST",{**merge,"lines":[{"skuId":SKU,"quantity":4}]},status=409)
assert other.call("/cart")==[]
line=next(l for l in buyer.call("/cart/items/"+SKU+"/selection","PATCH",{"checked":False}) if l["skuId"]==SKU)
assert not line["checked"]
buyer.call("/cart/items/"+SKU+"/selection","PATCH",{"checked":True})
print("PASS guest merge idempotent, rejects inactive/out-of-store SKU, selection is owner-scoped")

def address(text):
    return buyer.call("/addresses","POST",{"recipient":"验证联系人","phone":"15500000011","address":text})
a=address("验证城区第一条地址")
b=address("验证城区第二条地址")
assert a["isDefault"] and not b["isDefault"]
other.call("/addresses/"+b["id"]+"/default","PUT",status=404)
buyer.call("/addresses/"+b["id"]+"/default","PUT",status=204)
assert buyer.call("/addresses")[0]["id"]==b["id"]
edited=buyer.call("/addresses/"+b["id"],"PUT",{"recipient":"已更新联系人","phone":"15500000012","address":"验证城区编辑后地址"})
assert edited["isDefault"] and "****" in edited["phone"]
buyer.call("/addresses/"+b["id"],"DELETE",status=204)
assert buyer.call("/addresses")[0]["id"]==a["id"] and buyer.call("/addresses")[0]["isDefault"]
msg="自营客服验证 "+uuid.uuid4().hex
buyer.call("/shop-chat/"+str(CANONICAL),"POST",{"text":msg,"requestId":uuid.uuid4().hex})
buyer.call("/shop-chat/"+str(OLD_SHOP),status=404)
assert other.call("/shop-chat/"+str(CANONICAL))==[]
thread=next(t for t in support.call("/support/chat") if any(m["text"]==msg for m in t["messages"]))
support.call("/support/chat/"+thread["id"],"POST",{"text":"客服验证回复","requestId":uuid.uuid4().hex})
assert buyer.call("/shop-chat/"+str(CANONICAL))[-1]["text"]=="客服验证回复"
admin.call("/admin/users/"+viewer["id"]+"/staff-role","PATCH",{"role":"SUPPORT"},status=204)
other.call("/account",status=401)
print("PASS address CRUD/default fallback, masked PII, customer/support chat and staff revocation")

payload={"addressId":a["id"],"items":[{"skuId":SKU,"quantity":1}],"removeFromCart":False}
order=buyer.call("/orders","POST",payload,headers=idem())
id=order["id"]
assert buyer.call("/orders/"+id+"/pay?outcome=failure","POST",status=409)["code"]=="PAYMENT_SIMULATED_FAILURE"
assert buyer.call("/orders/"+id)["status"]==10
assert buyer.call("/orders/"+id+"/pay","POST")["status"]==20
support.call("/operations/orders/"+id+"/ship","POST",status=403)
assert ops.call("/operations/orders/"+id+"/ship","POST")["status"]==30
assert buyer.call("/orders/"+id+"/receive","POST")["status"]==50
history=buyer.call("/orders/"+id+"/history")
assert history["address"] and history["timeline"][-1]["status"]==50
other.call("/orders/"+id+"/history",status=401)
print("PASS simulated failure remains payable; ops shipment; receipt and order timeline")

seed=900100000000001000
sku_seed=900100000000002000
with mysql("product") as db, db.cursor() as c:
    c.executemany("""
        INSERT INTO product(id,shop_id,category_id,brand_id,name,summary,display_price,status,published_at)
        VALUES(%s,%s,820000000000001022,820000000000001102,%s,'验证用',%s,1,UTC_TIMESTAMP(3)-INTERVAL 60 DAY)
        ON DUPLICATE KEY UPDATE id=id
        """,[(seed+i,CANONICAL,"旧商品唯一检索码" if i==0 else f"末页夹具{i}",3200+i) for i in range(105)])
    c.executemany("""
        INSERT INTO product_sku(id,product_id,sku_code,spec_label,sale_price,list_price,status)
        VALUES(%s,%s,%s,'标准',%s,%s,1) ON DUPLICATE KEY UPDATE id=id
        """,[(sku_seed+i,seed+i,f"ref-p{i}",3200+i,3200+i) for i in range(105)])
found=guest.call("/catalog/products?"+urlencode({"q":"旧商品唯一检索码","maxCents":3200,"brand":"820000000000001102","sort":"price_asc"}))
assert [p["id"] for p in found["items"]]==[str(seed)]
assert guest.call("/catalog/products?"+urlencode({"q":"方寸","minCents":3200,"maxCents":3304,"limit":2,"sort":"price_asc"}))["nextCursor"]
path="/catalog/products?"+urlencode({"q":"方寸","minCents":3200,"maxCents":3304,"limit":50,"sort":"price_asc"})
seen=[]
for i in range(3):
    page=guest.call(path+("&"+urlencode({"before":cursor}) if i else ""))
    seen.extend(p["id"] for p in page["items"])
    cursor=page["nextCursor"]
assert len(seen)==len(set(seen))==105 and not cursor
print("PASS search finds product beyond old cap; brand/price cursor returns 105 products without duplicates")

base=900110000000001000+(time.time_ns()%10000000)*100
with mysql("order") as db, db.cursor() as c:
    for i in range(54):
        order_id=base+i
        c.execute("""
            INSERT INTO order_locator(order_id,user_id,shop_id,shard_no,status) VALUES(%s,%s,%s,%s,50) ON DUPLICATE KEY UPDATE order_id=order_id
            """,(order_id,actor["id"],CANONICAL,order_id&7))
        c.execute("""
            INSERT INTO order_flow(order_id,user_id,phase,due_at) VALUES(%s,%s,4,UTC_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE order_id=order_id
            """,(order_id,actor["id"]))
        c.execute(f"""
            INSERT INTO order_{order_id&7:02d}(id,user_id,shop_id,status,goods_amount,shipping_amount,discount_amount,payable_amount,expires_at)
            VALUES(%s,%s,%s,50,123,0,0,123,UTC_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE id=id
            """,(order_id,actor["id"],CANONICAL))
rows,headers=buyer.call("/orders?status=50",with_headers=True)
rest=buyer.call("/orders?status=50&before="+headers["X-Next-Cursor"])
assert len(rows)==50 and any(r["id"]==str(base) for r in rest)
assert {r["id"] for r in rows}.isdisjoint(r["id"] for r in rest)
assert len(ops.call("/operations/orders?limit=50"))==50
assert admin.call("/admin/overview")["orderCount"]==sql("order","SELECT COUNT(*) FROM order_flow")[0][0]
assert admin.call("/admin/overview")["orderCount"]>50
print("PASS 51st order visible; scope preserved; admin totals independent of page cap")
