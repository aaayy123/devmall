"""Check shortage handling against a disposable self-operated DEV API and its real cart database."""
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier
from uuid import uuid4

from refinement_fixtures import Client, idem, sql


def main(buyer=None):
    guest, other, operator = (Client() for _ in range(3))
    if buyer is None:
        buyer = Client()
        buyer.fresh()
    owner = buyer.call("/account")["id"]
    other.login("dev-buyer", "DevBuyer-2026!")
    operator.login("dev-operator", "DevOperator-2026!")
    name = "暂存验收-" + uuid4().hex[:10]
    product = operator.call("/operations/products/drafts", "POST", {
        "categoryId": "820000000000001022", "name": name, "summary": "购物车缺货拆分验收",
        "spec": "标准款", "saleCents": 1200, "listCents": 1500,
    }, headers=idem())
    sku = product["skuId"]
    root = "/operations/products/" + product["productId"]
    inventory = f"{root}/inventory/{sku}"
    operator.call(f"{root}/draft-inventory/{sku}", "POST", {"quantity": 3}, headers=idem())
    operator.call(root + "/publish", "POST", headers=idem())
    cart = "/cart/items/" + sku
    saved = "/cart/saved"
    change = saved + "/" + sku

    def adjust(before, delta):
        operator.call(inventory + "/adjustments", "POST", {
            "availableBefore": before, "quantity": delta, "reason": "缺货验收盘点",
        }, headers=idem())

    def restock(quantity):
        operator.call(inventory + "/restocks", "POST", {
            "quantity": quantity, "reason": "缺货验收补货",
        }, headers=idem())

    def current():
        row, = buyer.call("/cart")
        return row

    def later(quantity, restore):
        page = buyer.call(saved)
        item, = page["items"]
        assert (item["skuId"], item["quantity"], item["restoreQuantity"]) == (sku, quantity, restore)
        assert bool(item.get("restoreToken")) == (restore > 0)
        assert sql("cart", "SELECT quantity FROM cart_saved_item WHERE user_id=%s AND sku_id=%s",
                   (owner, sku)) == ((quantity,),)
        return item

    def replay(body):
        headers = idem()
        barrier = Barrier(2)

        def transfer():
            client = Client()
            client.token = buyer.token
            barrier.wait(timeout=5)
            client.call(change, "POST", body, headers=headers, status=204)

        with ThreadPoolExecutor(max_workers=2) as pool:
            calls = [pool.submit(transfer) for _ in range(2)]
            for call in calls:
                call.result()
        buyer.call(change, "POST", body, headers=idem() | {"Idempotency-Key": headers["Idempotency-Key"]}, status=204)
        buyer.call(change, "POST", body | {"token": "0" * 64}, headers=headers, status=409)
        buyer.call(change, "POST", body, headers=idem(), status=409)

    guest.call(saved, status=401)
    operator.call(saved, status=403)
    buyer.call(saved + "?after=0", status=400)
    for customer in (buyer, other):
        customer.call(cart, "POST")
        customer.call(cart, "PUT", {"quantity": 8})
    original = current()
    assert not original["available"]
    split = original["shortage"]
    assert (split["keepQuantity"], split["saveQuantity"]) == (3, 5)
    stale = {"action": "SPLIT", "token": split["token"]}
    guest.call(change, "POST", stale, headers=idem(), status=401)
    operator.call(change, "POST", stale, headers=idem(), status=403)
    other.call(change, "POST", stale, headers=idem(), status=409)
    assert not any(row["skuId"] == sku for row in other.call(saved)["items"])
    buyer.call(change, "POST", stale | {"token": "broken"}, headers=idem(), status=400)
    adjust(3, -1)
    buyer.call(change, "POST", stale, headers=idem(), status=409)
    stale["token"] = current()["shortage"]["token"]
    buyer.call(cart + "/selection", "PATCH", {"checked": False})
    buyer.call(change, "POST", stale, headers=idem(), status=409)
    assert current()["quantity"] == 8 and not buyer.call(saved)["items"]

    replay({"action": "SPLIT", "token": current()["shortage"]["token"]})
    row = current()
    assert row["available"] and row["quantity"] == 2 and not row["checked"]
    assert not row.get("shortage") and row["cartVersion"] != original["cartVersion"]
    first = later(6, 0)
    assert first["inCart"] == 2 and first["priceCents"] == 1200
    assert not buyer.call(saved + "?after=" + sku)["items"]
    other.call(change, "POST", {"action": "DISCARD", "token": first["discardToken"]}, headers=idem(), status=409)
    restock(2)
    restore = {"action": "RESTORE", "token": later(6, 2)["restoreToken"]}
    other.call(change, "POST", restore, headers=idem(), status=409)
    buyer.call(cart, "PUT", {"quantity": 1})
    buyer.call(change, "POST", restore, headers=idem(), status=409)
    restore["token"] = later(6, 3)["restoreToken"]
    replay(restore)
    assert current()["quantity"] == 4 and not current()["checked"]
    later(3, 0)

    adjust(4, -4)
    shortage = current()["shortage"]
    assert shortage["keepQuantity"] == 0 and shortage["saveQuantity"] == 4
    replay({"action": "SPLIT", "token": shortage["token"]})
    assert buyer.call("/cart") == []
    assert later(7, 0)["inCart"] == 0
    restock(2)
    ready = later(7, 2)
    adjust(2, -1)
    buyer.call(change, "POST", {"action": "RESTORE", "token": ready["restoreToken"]}, headers=idem(), status=409)
    assert not buyer.call("/cart")
    replay({"action": "RESTORE", "token": later(7, 1)["restoreToken"]})
    assert current()["quantity"] == 1 and not current()["checked"]
    later(6, 0)
    buyer.call(change, "POST", {"action": "DISCARD", "token": first["discardToken"]}, headers=idem(), status=409)
    restock(100)
    buyer.call(cart, "PUT", {"quantity": 98})
    replay({"action": "RESTORE", "token": later(6, 1)["restoreToken"]})
    assert current()["quantity"] == 99
    later(5, 0)
    buyer.call(cart, "DELETE")
    active = later(5, 5)
    operator.call(root + "/visibility", "PATCH", {"visible": False}, status=204)
    buyer.call(change, "POST", {"action": "RESTORE", "token": active["restoreToken"]}, headers=idem(), status=409)
    unavailable = later(5, 0)
    assert unavailable["name"] == name and unavailable["spec"] == "标准款" and unavailable.get("priceCents") is None
    replay({"action": "DISCARD", "token": unavailable["discardToken"]})
    assert buyer.call("/cart") == [] and not buyer.call(saved)["items"] and not buyer.call("/orders")
    assert sql("stock", "SELECT available_qty,reserved_qty,sold_qty FROM stock WHERE sku_id=%s", (sku,)) == ((101, 0, 0),)
    other.call(cart, "DELETE")
    print("PASS cart split, isolated persistent remainder, partial restoration, stale previews, replay and no checkout")


if __name__ == "__main__":
    main()
