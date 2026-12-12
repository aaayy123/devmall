"""Run against the isolated self-operated DEV API."""
from concurrent.futures import ThreadPoolExecutor
from uuid import uuid4

from refinement_fixtures import Client, idem


def main():
    guest, buyer, operator = Client(), Client(), Client()
    buyer.login("dev-buyer", "DevBuyer-2026!")
    operator.login("dev-operator", "DevOperator-2026!")
    draft = operator.call("/operations/products/drafts", "POST", {
        "categoryId": "820000000000001022", "name": "再购验证-" + uuid4().hex[:10],
        "summary": "再购验收", "spec": "蓝色", "saleCents": 1100, "listCents": 1500,
    }, headers=idem())
    product, sku = draft["productId"], draft["skuId"]
    root = f"/operations/products/{product}"
    operator.call(f"{root}/draft-inventory/{sku}", "POST", {"quantity": 3}, headers=idem())
    operator.call(root + "/publish", "POST", headers=idem())
    address = buyer.call("/addresses", "POST", {"recipient": "再购验证", "phone": "15500000128", "address": "验证路八号"})
    order = buyer.call("/orders", "POST", {
        "addressId": address["id"], "items": [{"skuId": sku, "quantity": 2}], "removeFromCart": False,
    }, headers=idem())
    path = "/cart/reorders/" + order["id"]
    guest.call(path, status=401)
    operator.call(path, status=403)
    first, = buyer.call(path)
    assert first["maxAdd"] == 1 and first["original"]["quantity"] == 2
    item = {"skuId": sku, "quantity": 1, "quoteToken": first["quoteToken"]}
    editor = operator.call(root + "/editor")
    body = {key: editor[key] for key in ("version", "name", "summary", "categoryId", "brandId")}
    body["variants"] = [{"id": sku, "saleCents": 1200, "listCents": 1500}]
    operator.call(root + "/editor", "PUT", body)
    buyer.call(path, "POST", {"items": [item]}, headers=idem(), status=409)
    line, = buyer.call(path)
    assert line["currentPriceCents"] == 1200 and line["original"]["priceCents"] == 1100
    item["quoteToken"] = line["quoteToken"]
    headers = idem()

    def add():
        client = Client()
        client.token = buyer.token
        client.call(path, "POST", {"items": [item]}, headers=headers, status=204)

    with ThreadPoolExecutor(max_workers=2) as pool:
        calls = [pool.submit(add) for _ in range(2)]
        for call in calls:
            call.result()
    buyer.call(path, "POST", {"items": [item | {"quantity": 2}]}, headers=headers, status=409)
    row, = buyer.call(path)
    assert row["inCart"] == 1 and row["maxAdd"] == 0
    assert buyer.call("/orders/" + order["id"])["totalCents"] == 2200
    buyer.call("/cart/items/" + sku, "DELETE")
    buyer.call("/orders/" + order["id"] + "/cancel", "POST")
    buyer.call("/addresses/" + address["id"], "DELETE", status=204)
    print("PASS reorder authorization, stock limit, stale price, concurrent retries and original snapshot")


if __name__ == "__main__":
    main()
