"""Verify operator replenishment and inventory adjustments in the isolated self-operated DEV API."""
from concurrent.futures import ThreadPoolExecutor
import csv
from io import StringIO
from threading import Barrier
from uuid import uuid4

from refinement_fixtures import Client, idem

LOW_STOCK = "/operations/inventory/low-stock"


def low_stock_item(client, sku, threshold):
    page, headers = client.call(f"{LOW_STOCK}?threshold={threshold}&afterSku={int(sku) - 1}", with_headers=True)
    assert headers.get("Cache-Control") == "no-store"
    return next((item for item in page["items"] if item["skuId"] == sku), None)


def assert_balance(client, inventory, sku, expected):
    variants = client.call(inventory)["variants"]
    assert len(variants) == 1
    variant = variants[0]
    assert variant["id"] == sku and variant["spec"] == "标准款"
    actual = tuple(variant[key] for key in ("capacityQty", "availableQty", "reservedQty", "soldQty"))
    assert actual == expected, (actual, expected)


def csv_rows(client, path, filename):
    content, headers = client.call(path, headers={"Accept": "text/csv"}, return_bytes=True, with_headers=True)
    assert headers.get_content_type() == "text/csv" and headers.get("Cache-Control") == "no-store"
    assert headers.get("Content-Disposition") == f'attachment; filename="{filename}"'
    assert content.startswith(b"\xef\xbb\xbf")
    return list(csv.reader(StringIO(content.decode("utf-8-sig"))))


def main():
    guest, operator, buyer, support = (Client() for _ in range(4))
    actor = operator.login("dev-operator", "DevOperator-2026!")
    buyer.login("dev-buyer", "DevBuyer-2026!")
    support.login("dev-support", "DevSupport-2026!")

    products = "/operations/products"
    seed = {
        "categoryId": "820000000000001022",
        "name": "运营补货QA-" + uuid4().hex[:10],
        "summary": "独立补货验证",
        "spec": "标准款",
        "saleCents": 1200,
        "listCents": 1500,
    }
    product = operator.call(f"{products}/drafts", "POST", seed, headers=idem())
    other = operator.call(f"{products}/drafts", "POST", seed | {"name": seed["name"] + " 隔离"}, headers=idem())
    pid, sku = product["productId"], product["skuId"]
    root = f"{products}/{pid}"
    inventory = f"{root}/inventory"
    restocks = f"{inventory}/{sku}/restocks"
    export = restocks + "/export"
    adjustments = f"{inventory}/{sku}/adjustments"
    adjustment_export = adjustments + "/export"
    change = {"quantity": 3, "reason": '=补货 "验收",复核'}
    adjustment = {"quantity": -3, "availableBefore": 3, "reason": '＋盘亏 "复核",货架'}
    request = idem()

    operator.call(adjustments, "POST", adjustment, headers=idem(), status=404)
    operator.call(restocks, "POST", change, headers=request, status=404)
    operator.call(f"{root}/draft-inventory/{sku}", "POST", {"quantity": 1}, headers=idem())
    assert low_stock_item(operator, sku, 1) is None
    assert operator.call(f"{root}/publish", "POST", headers=idem()) == {"productId": pid, "activatedSkus": 1}
    assert_balance(operator, inventory, sku, (1, 1, 0, 0))
    assert operator.call(restocks)["entries"] == []
    assert low_stock_item(operator, sku, 0) is None
    assert low_stock_item(operator, sku, 1) == {
        "productId": pid, "name": seed["name"], "skuId": sku, "spec": seed["spec"],
        "availableQty": 1, "reservedQty": 0, "waitingCount": 0,
    }
    assert operator.call(f"{inventory}?skuId={sku}") == operator.call(inventory)
    assert operator.call(f"{inventory}?skuId={other['skuId']}")["variants"] == []
    operator.call(f"{inventory}?skuId={sku}&afterSku={sku}", status=400)
    for query in ("threshold=-1", "threshold=1.5", "threshold=9000000000000001", "threshold=1&afterSku=0"):
        operator.call(f"{LOW_STOCK}?{query}", status=400)
    guest.call(f"{LOW_STOCK}?threshold=1", status=401)

    guest.call(inventory, status=401)
    guest.call(export, status=401)
    guest.call(adjustments, status=401)
    guest.call(adjustment_export, status=401)
    guest.call(restocks, "POST", change, headers=request, status=401)
    for client in (buyer, support):
        client.call(f"{LOW_STOCK}?threshold=1", status=403)
        client.call(inventory, status=403)
        client.call(restocks, status=403)
        client.call(export, status=403)
        client.call(adjustment_export, status=403)
        client.call(restocks, "POST", change, headers=request, status=403)
        client.call(adjustments, "POST", adjustment, headers=idem(), status=403)
    foreign_sku = f"{inventory}/{other['skuId']}/restocks"
    operator.call(foreign_sku, status=404)
    operator.call(foreign_sku + "/export", status=404)
    operator.call(foreign_sku, "POST", change, headers=request, status=404)
    operator.call(f"{inventory}/{other['skuId']}/adjustments", status=404)
    operator.call(f"{inventory}/{other['skuId']}/adjustments/export", status=404)
    operator.call(f"{products}/820000000000002001/inventory", status=404)
    for body in (change | {"quantity": 0}, change | {"quantity": 100001},
                 change | {"reason": "补"}, change | {"reason": "x" * 201}):
        operator.call(restocks, "POST", body, headers=idem(), status=400)
    assert_balance(operator, inventory, sku, (1, 1, 0, 0))
    print("PASS restock is limited to eligible own-store SKUs and authorized staff")

    address = buyer.call("/addresses", "POST", {"recipient": "补货验证", "phone": "15500000126", "address": "验证路六号"})
    checkout = {"addressId": address["id"], "items": [{"skuId": sku, "quantity": 1}], "removeFromCart": False}
    original = buyer.call("/orders", "POST", checkout, headers=idem())
    assert original["status"] == 10 and original["totalCents"] == 1200
    assert_balance(operator, inventory, sku, (1, 0, 1, 0))
    reserved_out = low_stock_item(operator, sku, 0)
    assert (reserved_out["availableQty"], reserved_out["reservedQty"]) == (0, 1)
    assert not guest.call(f"/catalog/products/{pid}")[0]["available"]

    start = Barrier(2, timeout=5)

    def restock():
        client = Client()
        client.token = operator.token
        retry = idem() | {"Idempotency-Key": request["Idempotency-Key"]}
        start.wait()
        return client.call(restocks, "POST", change, headers=retry)

    with ThreadPoolExecutor(max_workers=2) as pool:
        first = pool.submit(restock)
        second = pool.submit(restock)
        entry = first.result()
        assert second.result() == entry
    assert entry["id"] and entry["createdAt"] and entry["actorId"] == actor["id"]
    assert entry["quantity"] == 3 and entry["reason"] == change["reason"]
    assert operator.call(restocks, "POST", change, headers=request) == entry
    conflict = operator.call(restocks, "POST", change | {"quantity": 4}, headers=request, status=409)
    assert conflict["code"] == "STOCK_RESTOCK_CONFLICT"
    assert operator.call(restocks)["entries"] == [entry]
    assert operator.call(f"{restocks}?before={entry['id']}")["entries"] == []
    columns, row = csv_rows(operator, export, f"restocks-{sku}.csv")
    assert columns == ["流水号", "操作人编号", "补货时间 UTC", "补货数量", "补货原因"]
    assert row[:2] == ["'" + entry["id"], "'" + actor["id"]]
    assert row[2].endswith("Z") and row[3:] == ["3", "'" + change["reason"]]
    print("PASS CSV export scope, attachment format and formula-safe rows")
    assert_balance(operator, inventory, sku, (4, 3, 1, 0))
    assert low_stock_item(operator, sku, 1) is None
    print("PASS scoped low stock includes reserved-out SKUs and removes replenished SKUs above the threshold")
    assert guest.call(f"/catalog/products/{pid}")[0]["available"]
    print("PASS concurrent exact retries apply one replenishment and preserve the reserved unit")

    for bad in ({"quantity": 0}, {"availableBefore": -1}, {"quantity": 100001}, {"reason": "缺"}):
        operator.call(adjustments, "POST", adjustment | bad, headers=idem(), status=400)
    oversold = operator.call(adjustments, "POST", adjustment | {"quantity": -4}, headers=idem(), status=409)
    assert oversold["code"] == "STOCK_AVAILABLE_LIMIT"
    retryable = idem()
    stale = operator.call(adjustments, "POST", adjustment | {"availableBefore": 4}, headers=retryable, status=409)
    assert stale["code"] == "STOCK_ADJUSTMENT_STALE"
    assert operator.call(adjustments)["entries"] == []
    assert_balance(operator, inventory, sku, (4, 3, 1, 0))

    def reduce_stock():
        client = Client()
        client.token = operator.token
        retry = idem() | {"Idempotency-Key": retryable["Idempotency-Key"]}
        start.wait()
        return client.call(adjustments, "POST", adjustment, headers=retry)

    with ThreadPoolExecutor(max_workers=2) as pool:
        first = pool.submit(reduce_stock)
        second = pool.submit(reduce_stock)
        reduced = first.result()
        assert second.result() == reduced
    assert reduced["id"] and reduced["createdAt"] and reduced["actorId"] == actor["id"]
    assert reduced["quantity"] == -3 and reduced["reason"] == adjustment["reason"]
    assert reduced["availableBefore"] == 3 and reduced["availableAfter"] == 0
    assert low_stock_item(operator, sku, 0)["availableQty"] == 0
    assert operator.call(adjustments, "POST", adjustment, headers=retryable) == reduced
    mismatch = operator.call(adjustments, "POST", adjustment | {"reason": "改过的盘点原因"}, headers=retryable, status=409)
    assert mismatch["code"] == "STOCK_ADJUSTMENT_CONFLICT"
    assert_balance(operator, inventory, sku, (1, 0, 1, 0))
    assert not guest.call(f"/catalog/products/{pid}")[0]["available"]
    print("PASS stale count rollback, adjustment replay, and reservation protection")

    assert buyer.call(f"/orders/{original['id']}/cancel", "POST")["status"] == 60
    assert_balance(operator, inventory, sku, (1, 1, 0, 0))
    reordered = buyer.call("/orders", "POST", checkout, headers=idem())
    assert reordered["status"] == 10 and reordered["id"] != original["id"]
    assert_balance(operator, inventory, sku, (1, 0, 1, 0))
    assert buyer.call(f"/orders/{reordered['id']}/pay", "POST")["status"] == 20
    assert_balance(operator, inventory, sku, (1, 0, 0, 1))
    increased = operator.call(adjustments, "POST",
                              {"quantity": 2, "availableBefore": 0, "reason": "盘盈复核"}, headers=idem())
    assert increased["availableBefore"] == 0 and increased["availableAfter"] == 2
    assert_balance(operator, inventory, sku, (3, 2, 0, 1))
    assert operator.call(adjustments)["entries"] == [increased, reduced]
    assert operator.call(f"{adjustments}?before={increased['id']}")["entries"] == [reduced]
    columns, addition, deduction = csv_rows(operator, adjustment_export, f"adjustments-{sku}.csv")
    assert columns == ["流水号", "操作人编号", "盘点时间 UTC", "盘点差异", "调整前可售", "调整后可售", "盘点原因"]
    assert addition[:2] == ["'" + increased["id"], "'" + actor["id"]]
    assert deduction[:2] == ["'" + reduced["id"], "'" + actor["id"]]
    assert addition[2].endswith("Z") and addition[3:] == ["2", "0", "2", "盘盈复核"]
    assert deduction[2].endswith("Z") and deduction[3:] == ["-3", "3", "0", "'" + adjustment["reason"]]
    print("PASS adjustment CSV preserves audit scope, quantity changes and formula-safe reasons")
    assert operator.call(restocks)["entries"] == [entry]
    buyer.call("/addresses/" + address["id"], "DELETE", status=204)
    print("PASS adjusted inventory supports checkout, payment, and accurate reserved and sold quantities")


if __name__ == "__main__":
    main()
