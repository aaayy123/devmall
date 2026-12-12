"""Verify manual shipment, replay and order visibility in the isolated DEV API."""
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier
from uuid import uuid4

from refinement_fixtures import Client, idem
from verify_order_after_sale import verify_after_sales, verify_unpaid


def main(other=None):
    guest, buyer, operator, support = (Client() for _ in range(4))
    buyer.login("dev-buyer", "DevBuyer-2026!")
    if other is None:
        other = Client()
        other.fresh()
    operator.login("dev-operator", "DevOperator-2026!")
    support.login("dev-support", "DevSupport-2026!")
    product = operator.call("/operations/products/drafts", "POST", {
        "categoryId": "820000000000001022", "name": "物流验收-" + uuid4().hex[:10],
        "summary": "物流验收专用库存", "spec": "标准款", "saleCents": 1200, "listCents": 1500,
    }, headers=idem())
    product_path = "/operations/products/" + product["productId"]
    operator.call(product_path + "/draft-inventory/" + product["skuId"], "POST", {"quantity": 2}, headers=idem())
    operator.call(product_path + "/publish", "POST", headers=idem())
    address = buyer.call("/addresses", "POST", {"recipient": "运单验收", "phone": "15500000129", "address": "测试路九号"})
    checkout = {"addressId": address["id"], "removeFromCart": False,
                "items": [{"skuId": product["skuId"], "quantity": 1}]}
    order = buyer.call("/orders", "POST", checkout, headers=idem())
    order_path = f"/orders/{order['id']}"
    verify_unpaid(buyer, order["id"])
    ops = f"/operations/orders/{order['id']}"
    payload = {"carrier": "验收快递", "trackingNumber": "001-AB29"}
    assert operator.call(ops)["id"] == order["id"]
    assert support.call(f"/support/orders/{order['id']}")["id"] == order["id"]
    buyer.call(ops, status=403)
    support.call(ops, status=403)
    operator.call("/operations/orders/9223372036854775807", status=404)
    support.call("/support/orders/0", status=400)
    assert buyer.call(order_path + "/history")["shipment"] is None
    operator.call(ops + "/shipment", status=404)
    guest.call(ops + "/shipment", status=401)
    buyer.call(ops + "/ship", "POST", payload, status=403)
    support.call(ops + "/ship", "POST", payload, status=403)
    support.call(ops + "/shipment", status=403)
    other.call(order_path + "/history", status=404)
    assert operator.call(ops + "/ship", "POST", payload, status=409)["code"] == "ORDER_STATE_CHANGED"
    assert buyer.call(order_path + "/pay", "POST")["status"] == 20
    for invalid in ({"carrier": "\u200b"}, {"trackingNumber": "ZZ 12"}, {"trackingNumber": "X" * 81}):
        operator.call(ops + "/ship", "POST", payload | invalid, status=400)

    starts = Barrier(2, timeout=5)

    def ship():
        client = Client()
        client.token = operator.token
        starts.wait()
        return client.call(ops + "/ship", "POST", payload)

    with ThreadPoolExecutor(max_workers=2) as pool:
        first, second = pool.submit(ship), pool.submit(ship)
        assert first.result()["status"] == second.result()["status"] == 30

    shipment = operator.call(ops + "/shipment")
    assert {key: shipment[key] for key in payload} == payload and shipment["shippedAt"] > 0
    assert operator.call(ops + "/ship", "POST", payload | {"trackingNumber": "DIFFERENT"}, status=409)["code"] == "SHIPMENT_CONFLICT"
    assert buyer.call(order_path + "/receive", "POST")["status"] == 50
    assert operator.call(ops)["status"] == 50
    assert operator.call(ops + "/ship", "POST", payload)["status"] == 50
    history = buyer.call(order_path + "/history")
    assert history["shipment"] == shipment
    assert [step["status"] for step in history["timeline"]] == [10, 20, 30, 50]
    other.call(order_path + "/history", status=404)
    print("PASS staff exact lookup, shipment scope, validation, concurrent replay and tracking after receipt")

    legacy = buyer.call("/orders", "POST", checkout, headers=idem())
    legacy_path = f"/orders/{legacy['id']}"
    legacy_ops = f"/operations/orders/{legacy['id']}"
    buyer.call(legacy_path + "/pay", "POST")
    assert operator.call(legacy_ops + "/ship", "POST")["status"] == 30
    assert buyer.call(legacy_path + "/history")["shipment"] is None
    operator.call(legacy_ops + "/shipment", status=404)
    assert operator.call(legacy_ops + "/ship", "POST", payload, status=409)["code"] == "SHIPMENT_CONFLICT"
    verify_after_sales(guest, buyer, other, operator, support, order["id"], legacy["id"])
    buyer.call("/addresses/" + address["id"], "DELETE", status=204)
    print("PASS legacy shipment without metadata remains compatible")


if __name__ == "__main__":
    main()
