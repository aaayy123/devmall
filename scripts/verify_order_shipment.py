"""Verify manual shipment, replay and order visibility in the isolated DEV API."""
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier

from refinement_fixtures import Client, idem


def main():
    guest, buyer, other, operator, support = (Client() for _ in range(5))
    buyer.fresh()
    other.fresh()
    operator.login("dev-operator", "DevOperator-2026!")
    support.login("dev-support", "DevSupport-2026!")
    product = next(row for row in guest.call("/catalog")["products"] if row["available"])
    address = buyer.call("/addresses", "POST", {"recipient": "运单验收", "phone": "15500000129", "address": "测试路九号"})
    checkout = {"addressId": address["id"], "removeFromCart": False,
                "items": [{"skuId": product["skuId"], "quantity": 1}]}
    order = buyer.call("/orders", "POST", checkout, headers=idem())
    order_path = f"/orders/{order['id']}"
    ops = f"/operations/orders/{order['id']}"
    payload = {"carrier": "验收快递", "trackingNumber": "001-AB29"}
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
    assert operator.call(ops + "/ship", "POST", payload)["status"] == 50
    history = buyer.call(order_path + "/history")
    assert history["shipment"] == shipment
    assert [step["status"] for step in history["timeline"]] == [10, 20, 30, 50]
    other.call(order_path + "/history", status=404)
    print("PASS shipment scope, input validation, concurrent replay and customer tracking after receipt")

    legacy = buyer.call("/orders", "POST", checkout, headers=idem())
    legacy_path = f"/orders/{legacy['id']}"
    legacy_ops = f"/operations/orders/{legacy['id']}"
    buyer.call(legacy_path + "/pay", "POST")
    assert operator.call(legacy_ops + "/ship", "POST")["status"] == 30
    assert buyer.call(legacy_path + "/history")["shipment"] is None
    operator.call(legacy_ops + "/shipment", status=404)
    assert operator.call(legacy_ops + "/ship", "POST", payload, status=409)["code"] == "SHIPMENT_CONFLICT"
    print("PASS legacy shipment without metadata remains compatible")


if __name__ == "__main__":
    main()
