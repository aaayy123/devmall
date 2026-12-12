"""Exercise one-shot SKU arrival subscriptions using an isolated self-operated DEV API."""
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier
from uuid import uuid4

from refinement_fixtures import Client, idem
from verify_stock_restock import low_stock_item

WAITING = "/products/arrival-subscriptions"
IN_STOCK = {"subscribed": False, "available": True}
OUT_OF_STOCK = {"subscribed": False, "available": False}
SUBSCRIBED = {"subscribed": True, "available": False}


def concurrent_put(client, path, status=200):
    start = Barrier(2, timeout=5)

    def write():
        session = Client()
        session.token = client.token
        start.wait()
        return session.call(path, "PUT", status=status)

    with ThreadPoolExecutor(max_workers=2) as pool:
        first, second = pool.submit(write), pool.submit(write)
        result = first.result()
        assert second.result() == result
        return result


def make_product(operator, buyer):
    seed = {"name": "到货订阅QA-" + uuid4().hex[:10], "summary": "分规格订阅提醒",
            "categoryId": "820000000000001022", "spec": "原味", "saleCents": 1200, "listCents": 1500}
    draft = operator.call("/operations/products/drafts", "POST", seed, headers=idem())
    product, original = draft["productId"], draft["skuId"]
    root = f"/operations/products/{product}"
    buyer.call(f"/products/{product}/skus/{original}/arrival", "PUT", status=404)
    view = operator.call(root + "/editor")
    edit = {key: view[key] for key in ("version", "categoryId", "brandId", "name", "summary")}
    edit["variants"] = [{"spec": "微甜", "saleCents": 1300, "listCents": 1500}]
    operator.call(root + "/editor", "PUT", edit)
    variants = operator.call(root + "/editor")["variants"]
    sku = next(row["id"] for row in variants if row["id"] != original)
    for variant in (original, sku):
        operator.call(f"{root}/draft-inventory/{variant}", "POST", {"quantity": 1}, headers=idem())
    operator.call(root + "/publish", "POST", headers=idem())
    return product, original, sku


def main(buyer=None, other=None):
    guest, operator = Client(), Client()
    operator.login("dev-operator", "DevOperator-2026!")
    if buyer is None:
        buyer = Client()
        buyer.fresh()
    if other is None:
        other = Client()
        other.fresh()
    product, original, sku = make_product(operator, buyer)
    root = f"/operations/products/{product}"
    availability = f"/products/{product}/skus/{sku}/arrival"
    original_path = f"/products/{product}/skus/{original}/arrival"
    adjustments = f"{root}/inventory/{sku}/adjustments"
    restocks = f"{root}/inventory/{sku}/restocks"
    target = {"productId": product, "skuId": sku}

    def notices(client):
        return [row for row in client.call("/notifications") if (row.get("arrival") or {}).get("productId") == product]

    def count(expected):
        item = low_stock_item(operator, sku, 0)
        assert set(item) == {"productId", "name", "skuId", "spec", "availableQty", "reservedQty", "waitingCount"}
        assert item["waitingCount"] == expected and item["spec"] == "微甜"

    for client, status in ((guest, 401), (operator, 403)):
        client.call(WAITING, status=status)
        for method in ("GET", "PUT", "DELETE"):
            client.call(availability, method, status=status)
    buyer.call(f"/products/1/skus/{sku}/arrival", "PUT", status=404)
    buyer.call(WAITING + "?before=0", status=400)
    assert buyer.call(availability, "PUT") == IN_STOCK
    assert buyer.call(WAITING)["items"] == []
    address = buyer.call("/addresses", "POST", {"recipient": "到货验证", "phone": "15500000126", "address": "验证路六号"})
    order = buyer.call("/orders", "POST", {"addressId": address["id"], "items": [{"skuId": sku, "quantity": 1}],
                                          "removeFromCart": False}, headers=idem())
    state, headers = buyer.call(availability, with_headers=True)
    assert state == OUT_OF_STOCK and headers.get("Cache-Control") == "no-store"
    assert buyer.call(original_path, "PUT") == IN_STOCK
    assert concurrent_put(buyer, availability) == SUBSCRIBED
    assert buyer.call(availability) == SUBSCRIBED
    assert other.call(availability) == OUT_OF_STOCK
    pending, headers = buyer.call(WAITING, with_headers=True)
    assert headers.get("Cache-Control") == "no-store" and pending["nextCursor"] is None
    first, = pending["items"]
    assert first["skuId"] == sku and first["productId"] == product and first["spec"] == "微甜"
    assert buyer.call(WAITING + "?before=" + first["id"])["items"] == []
    assert other.call(WAITING)["items"] == [] and notices(buyer) == []
    read = f"/notifications/arrival-{first['id']}/read"
    buyer.call(read, "PUT", status=404)
    assert other.call(availability, "PUT") == SUBSCRIBED
    count(2)
    assert other.call(availability + "?subscription=" + first["id"], "DELETE") == SUBSCRIBED
    for _ in range(2):
        assert other.call(availability, "DELETE") == OUT_OF_STOCK
    count(1)
    print("PASS customer-only access, SKU scope, concurrent subscription, anonymous counts and cancellation")

    buyer.call(f"/orders/{order['id']}/cancel", "POST")
    assert buyer.call(availability) == IN_STOCK
    assert buyer.call(WAITING)["items"] == []
    # Force a second stockout before the customer opens the inbox.
    decrease = {"quantity": -1, "availableBefore": 1, "reason": "盘亏核对"}
    operator.call(adjustments, "POST", decrease, headers=idem())
    count(0)
    first_notice, = notices(buyer)
    assert first_notice["id"] == "arrival-" + first["id"] and first_notice["arrival"] == target
    assert "微甜" in first_notice["content"] and not first_notice["read"]
    assert notices(buyer) == [first_notice]
    guest.call(read, "PUT", status=401)
    for client in (operator, other):
        assert notices(client) == []
        client.call(read, "PUT", status=404)
    concurrent_put(buyer, read, status=204)
    first_notice["read"] = True
    assert notices(buyer) == [first_notice]
    print("PASS reservation release survives a short availability window and reads are scoped and idempotent")

    assert buyer.call(availability, "PUT") == SUBSCRIBED
    assert buyer.call(availability + "?subscription=" + first["id"], "DELETE") == SUBSCRIBED
    count(1)
    replenishment = {"quantity": 1, "reason": "补入新批次"}
    replay = idem()
    operator.call(restocks, "POST", replenishment, headers=replay)
    operator.call(restocks, "POST", replenishment, headers=replay)
    second, previous = notices(buyer)
    assert previous == first_notice and second["id"] != previous["id"] and second["arrival"] == target
    assert not second["read"] and buyer.call(availability, "PUT") == IN_STOCK
    operator.call(adjustments, "POST", decrease, headers=idem())
    assert buyer.call(availability, "PUT") == SUBSCRIBED
    assert other.call(availability, "PUT") == SUBSCRIBED
    count(2)
    operator.call(adjustments, "POST", {"quantity": 1, "availableBefore": 2, "reason": "过期盘点"}, headers=idem(), status=409)
    count(2)
    operator.call(adjustments, "POST", {"quantity": 1, "availableBefore": 0, "reason": "盘盈核对"}, headers=idem())
    latest, *history = notices(buyer)
    assert latest["arrival"] == target and history == [second, previous]
    separate, = notices(other)
    assert separate["arrival"] == target and separate["id"] != latest["id"]
    print("PASS replenishment replay, stale adjustment rollback, positive adjustment and multiple arrival cycles")

    operator.call(adjustments, "POST", decrease, headers=idem())
    assert other.call(availability, "PUT") == SUBSCRIBED
    saved, = other.call(WAITING)["items"]
    operator.call(root + "/visibility", "PATCH", {"visible": False}, status=204)
    other.call(availability, "PUT", status=404)
    assert notices(buyer) == []
    buyer.call(read, "PUT", status=404)
    assert other.call(availability + "?subscription=" + saved["id"], "DELETE") == OUT_OF_STOCK
    assert other.call(WAITING)["items"] == []
    operator.call(root + "/visibility", "PATCH", {"visible": True}, status=204)
    assert notices(buyer) == [latest, second, previous]
    operator.call(root + "/visibility", "PATCH", {"visible": False}, status=204)
    buyer.call("/addresses/" + address["id"], "DELETE", status=204)
    print("PASS delisting hides arrival history, permits cancellation and preserves notices for relisting")


if __name__ == "__main__":
    main()
