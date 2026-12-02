"""Exercises retries and crash boundaries on a disposable, single-store DEV environment."""
from refinement_fixtures import Client,mysql,sql,idem
import time

SKU=820000000000003004
SHOP=820000000000000002
PID=820000000000002004
buyer=Client()
account=buyer.fresh()
user=int(account["id"])
address=buyer.call("/addresses","POST",{"recipient":"订单验证","phone":"15500000021","address":"验证路订单地址二十一号"})

def add_sku():
    return next(r for r in buyer.call("/cart/items/"+str(SKU),"POST") if r["skuId"]==str(SKU))

def await_closed(order):
    start=time.monotonic()
    while time.monotonic()-start < 25:
        result=buyer.call("/orders/"+str(order))
        if result["status"]==60:
            assert result["phase"]==5 and result["failure"]=="ORDER_EXPIRED", result
            return
        time.sleep(.4)
    raise AssertionError("order recovery did not close the expired order")

old=add_sku()
payload={"addressId":address["id"],"items":[{"skuId":str(SKU),"quantity":1,"cartVersion":old["cartVersion"]}],"removeFromCart":True}
h=idem()
created=buyer.call("/orders","POST",payload,headers=h)
oid=int(created["id"])
assert not buyer.call("/cart")
new=add_sku()
assert new["quantity"]==1 and new["cartVersion"]!=old["cartVersion"]
# Model a crash after the cart write but before the order-side delivery acknowledgement.
sql("order","UPDATE order_cart_cleanup SET completed=0,retry_at=UTC_TIMESTAMP(3) WHERE order_id=%s",(oid,))
assert buyer.call("/orders","POST",payload,headers=h)["id"]==str(oid)
line=buyer.call("/cart")[0]
assert line["cartVersion"]==new["cartVersion"] and line["quantity"]==1
assert sql("order","SELECT completed FROM order_cart_cleanup WHERE order_id=%s",(oid,))==((1,),)
assert buyer.call("/orders","POST",payload,headers=idem(),status=409)["code"]=="CART_CHANGED"
print("PASS checkout replay and lost cleanup acknowledgement preserve same-quantity re-add")

available_before=sql("stock","SELECT available_qty,reserved_qty FROM stock WHERE sku_id=%s",(SKU,))[0]
# Stock commit already happened; simulate the process loss before PREPARE -> READY.
sql("order","UPDATE order_flow SET phase=0,due_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND,retry_at=UTC_TIMESTAMP(3) WHERE order_id=%s",(oid,))
buyer.call("/orders/"+str(oid)+"/pay","POST",status=409)
await_closed(oid)
assert sql("stock","SELECT state FROM stock_order_guard WHERE order_id=%s",(oid,))==((3,),)
available_after=sql("stock","SELECT available_qty,reserved_qty FROM stock WHERE sku_id=%s",(SKU,))[0]
assert available_after==(available_before[0]+1,available_before[1]-1)
buyer.call("/orders/"+str(oid)+"/cancel","POST")
assert sql("stock","SELECT COUNT(*) FROM stock_log WHERE order_id=%s AND status=3",(oid,))==((1,),)
print("PASS expiry after stock commit and before READY releases stock exactly once")

# Model a process loss after inserting the order draft but before any inventory request.
pending=910200000000000000+(time.time_ns()%1000000000)
with mysql("order") as db, db.cursor() as c:
    db.begin()
    c.execute("INSERT INTO order_locator(order_id,user_id,shop_id,shard_no,status) VALUES(%s,%s,%s,%s,10)",(pending,user,SHOP,pending&7))
    c.execute(f"""
        INSERT INTO order_{pending&7:02d}(id,user_id,shop_id,status,goods_amount,shipping_amount,discount_amount,payable_amount,expires_at)
        VALUES(%s,%s,%s,10,8900,0,0,8900,UTC_TIMESTAMP(3)-INTERVAL 1 SECOND)
        """,(pending,user,SHOP))
    c.execute(f"""
        INSERT INTO order_item_{pending&7:02d}(id,order_id,user_id,shop_id,product_id,sku_id,product_name,sku_label,sale_price,quantity,line_amount)
        VALUES(%s,%s,%s,%s,%s,%s,'验证杯','标准',8900,1,8900)
        """,(pending+100,pending,user,SHOP,PID,SKU))
    c.execute("""
        INSERT INTO order_flow(order_id,user_id,phase,due_at,retry_at)
        VALUES(%s,%s,0,UTC_TIMESTAMP(3)-INTERVAL 1 SECOND,UTC_TIMESTAMP(3))
        """,(pending,user))
    db.commit()
await_closed(pending)
assert sql("stock","SELECT state FROM stock_order_guard WHERE order_id=%s",(pending,))==((3,),)
assert sql("stock","SELECT COUNT(*) FROM stock_lock_record WHERE order_id=%s",(pending,))==((0,),)
assert sql("stock","SELECT COUNT(*) FROM stock_log WHERE order_id=%s",(pending,))==((0,),)
assert sql("stock","SELECT available_qty,reserved_qty FROM stock WHERE sku_id=%s",(SKU,))[0]==available_after
print("PASS expired PREPARE without reservation closes without creating stock movement")
