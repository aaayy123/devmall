"""Read-only picking previews for two orders created in the isolated self-operated DEV fixture."""
from uuid import uuid4

from refinement_fixtures import Client, idem, sql


def main():
    guest, buyer, operator, support, admin = (Client() for _ in range(5))
    buyer.login("dev-buyer", "DevBuyer-2026!")
    operator.login("dev-operator", "DevOperator-2026!")
    support.login("dev-support", "DevSupport-2026!")
    admin.login("dev-admin", "DevAdmin-2026!")
    url = "/operations/orders/picking-list"
    sample = {"orderIds": ["1"]}
    guest.call(url, "POST", sample, status=401)
    buyer.call(url, "POST", sample, status=403)
    support.call(url, "POST", sample, status=403)
    for ids in ([], [None], ["0"], ["1"] * 21, ["9223372036854775808"]):
        operator.call(url, "POST", {"orderIds": ids}, status=400)
    operator.call(url, "POST", sample | {"quantity": 10}, status=400)

    name = "拣货验收-" + uuid4().hex[:10]
    product = operator.call("/operations/products/drafts", "POST", {
        "categoryId": "820000000000001022", "name": name, "summary": "分装验证",
        "spec": "标准款", "saleCents": 1200, "listCents": 1500,
    }, headers=idem())
    root = "/operations/products/" + product["productId"]
    sku = product["skuId"]
    view = operator.call(root + "/editor")
    fields = {k: view[k] for k in ("version", "categoryId", "brandId", "name", "summary")}
    operator.call(root + "/editor", "PUT", fields | {
        "variants": [{"spec": "大号", "saleCents": 1500, "listCents": 1700}],
    })
    other = next(row["id"] for row in operator.call(root + "/editor")["variants"] if row["id"] != sku)
    for variant in (sku, other):
        operator.call(root + "/draft-inventory/" + variant, "POST", {"quantity": 10}, headers=idem())
    operator.call(root + "/publish", "POST", headers=idem())
    address = buyer.call("/addresses", "POST", {
        "recipient": "分装验证", "phone": "15500000130", "address": "验收街二号",
    })

    def order(items):
        return buyer.call("/orders", "POST", {
            "addressId": address["id"], "items": items, "removeFromCart": False,
        }, headers=idem())["id"]

    first = order([{"skuId": sku, "quantity": 2}, {"skuId": other, "quantity": 1}])
    second = order([{"skuId": sku, "quantity": 3}])
    assert buyer.call(f"/orders/{first}/pay", "POST")["status"] == 20
    missing = "9223372036854775807"
    partial = operator.call(url, "POST", {"orderIds": [first, second, first, missing]})
    assert partial["totalQuantity"] == 3 and partial["duplicates"] == 1
    assert partial["excluded"] == [
        {"orderId": second, "reason": "STATUS_CHANGED"}, {"orderId": missing, "reason": "UNAVAILABLE"},
    ]
    assert buyer.call(f"/orders/{second}/pay", "POST")["status"] == 20
    operator.call(root + "/visibility", "PATCH", {"visible": False}, status=204)
    body = {"orderIds": [second, first, second]}
    for actor in (operator, admin, operator):
        result, headers = actor.call(url, "POST", body, with_headers=True)
        assert "no-store" in headers["Cache-Control"]
        assert set(result) == {"summary", "packs", "excluded", "totalQuantity", "duplicates", "checkedAt"}
        assert result["checkedAt"] > 0 and result["totalQuantity"] == 6 and not result["excluded"]
        assert result["duplicates"] == 1
        assert {row["skuId"]: row for row in result["summary"]} == {
            sku: {"skuId": sku, "name": name, "spec": "标准款", "quantity": 5, "orderCount": 2},
            other: {"skuId": other, "name": name, "spec": "大号", "quantity": 1, "orderCount": 1},
        }
        assert [(pack["orderId"], pack["quantity"]) for pack in result["packs"]] == [(second, 3), (first, 3)]
        for pack in result["packs"]:
            assert set(pack) == {"orderId", "quantity", "items"}
            assert all(set(item) == {"skuId", "name", "spec", "quantity"} for item in pack["items"])
            actual = {item["skuId"]: item["quantity"] for item in pack["items"]}
            assert actual == ({sku: 3} if pack["orderId"] == second else {sku: 2, other: 1})
    for oid in (first, second):
        assert operator.call("/operations/orders/" + oid)["status"] == 20
        history = buyer.call("/orders/" + oid + "/history")
        assert history["shipment"] is None and [r["status"] for r in history["timeline"]] == [10, 20]
    assert sql("order", "SELECT COUNT(*) FROM order_shipment WHERE order_id IN (%s,%s)", (first, second)) == ((0,),)
    buyer.call("/addresses/" + address["id"], "DELETE", status=204)
    print("PASS picking roles, invalid IDs, status, duplicates, snapshots, SKU totals, per-order packs and no shipping")


if __name__ == "__main__":
    main()
