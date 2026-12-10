"""Verify the operations product editor with an isolated self-operated DEV API."""
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urlencode
from uuid import uuid4

from refinement_fixtures import Client, idem
from verify_catalog_taxonomy import run as verify_taxonomy


def edit_body(view, **changes):
    fields = {key: view[key] for key in ("version", "categoryId", "brandId", "name", "summary")}
    return fields | {"variants": []} | changes


guest, operator, buyer, support = (Client() for _ in range(4))
operator.login("dev-operator", "DevOperator-2026!")
buyer.login("dev-buyer", "DevBuyer-2026!")
support.login("dev-support", "DevSupport-2026!")
marker = "运营编辑QA-" + uuid4().hex[:10]
seed = {"categoryId": "820000000000001022", "name": marker, "summary": "原简介", "spec": "标准",
        "saleCents": 1200, "listCents": 1500}
products = "/operations/products"
drafts = products + "/drafts"
product = operator.call(drafts, "POST", seed, headers=idem())
other = operator.call(drafts, "POST", seed | {"name": marker + " 隔离"}, headers=idem())
pid, sku = product["productId"], product["skuId"]
root = f"/operations/products/{pid}"
path = root + "/editor"
view = operator.call(path)
assert view["version"] == "0" and view["status"] == 0 and view["variants"][0]["id"] == sku
guest.call(path, status=401)
for client in (buyer, support):
    client.call(path, status=403)
    client.call(path, "PUT", edit_body(view), status=403)
operator.call("/operations/products/820000000000002001/editor", status=404)
operator.call(path, "PUT", edit_body(view, shopId="1"), status=400)
assert operator.call(path, "PUT", edit_body(view, categoryId="820000000000001002"), status=400)["code"] == "INVALID_CATALOG_CATEGORY"
assert operator.call(path, "PUT", edit_body(view, brandId="1"), status=400)["code"] == "INVALID_CATALOG_BRAND"
variant = {"id": sku, "spec": "加厚", "saleCents": 1300, "listCents": 1600}
operator.call(path, "PUT", edit_body(view, variants=[variant | {"id": other["skuId"]}]), status=404)
operator.call(path, "PUT", edit_body(view, variants=[variant, variant]), status=400)
operator.call(path, "PUT", edit_body(view, variants=[variant | {"saleCents": 1601}]), status=400)
assert operator.call(path, "PUT", edit_body(view))["version"] == "0"

brand = "820000000000001102"
body = edit_body(view, brandId=brand, variants=[variant])


def race(summary):
    client = Client()
    client.token = operator.token
    try:
        return client.call(path, "PUT", body | {"summary": summary})["version"]
    except AssertionError as failure:
        details = failure.args[0]
        assert details[2] == 409 and details[4]["code"] == "CATALOG_EDIT_CONFLICT", details
        return "conflict"


with ThreadPoolExecutor(max_workers=2) as pool:
    assert Counter(pool.map(race, ("新简介 🍵", "另一份简介"))) == {"1": 1, "conflict": 1}
updated = operator.call(path)
assert updated["version"] == "1" and updated["brandId"] == brand and updated["status"] == 0
assert updated["variants"] == [variant | {"enabled": False}]
guest.call(f"/catalog/products/{pid}", status=404)
assert operator.call(path, "PUT", body, status=409)["code"] == "CATALOG_EDIT_CONFLICT"
print("PASS scoped editing, request validation, concurrent version conflicts and draft visibility")

inventory = root + "/draft-inventory"
publish = root + "/publish"
addition = {"spec": "大容量", "saleCents": 1350, "listCents": 1700}
duplicate = edit_body(updated, variants=[addition, addition | {"spec": variant["spec"]}])
assert operator.call(path, "PUT", duplicate, status=409)["code"] == "CATALOG_DUPLICATE_SPEC"
assert operator.call(path) == updated
assert operator.call(path, "PUT", edit_body(updated, variants=[addition]))["version"] == "2"
expanded = operator.call(path)
assert expanded["version"] == "2" and expanded["status"] == 0 and len(expanded["variants"]) == 2
extra = next(row for row in expanded["variants"] if row["id"] != sku)
extra_sku = extra["id"]
assert extra == addition | {"id": extra_sku, "enabled": False}
rename_to_existing = edit_body(expanded, variants=[variant | {"spec": addition["spec"]}])
assert operator.call(path, "PUT", rename_to_existing, status=409)["code"] == "CATALOG_DUPLICATE_SPEC"
assert operator.call(path) == expanded
assert {row["id"]: row["initialQuantity"] for row in operator.call(inventory)} == {sku: None, extra_sku: None}
guest.call(f"/catalog/products/{pid}", status=404)

operator.call(f"{inventory}/{sku}", "POST", {"quantity": 5}, headers=idem())
assert operator.call(publish, "POST", headers=idem(), status=409)["code"] == "DRAFT_STOCK_REQUIRED"
assert operator.call(path)["status"] == 0
operator.call(f"{inventory}/{extra_sku}", "POST", {"quantity": 3}, headers=idem())
assert operator.call(publish, "POST", headers=idem()) == {"productId": pid, "activatedSkus": 2}
assert {row["skuId"]: row["priceCents"] for row in guest.call(f"/catalog/products/{pid}") if row["available"]} == {
    sku: 1300, extra_sku: 1350,
}
print("PASS draft SKU addition, duplicate rejection and all-specifications stock gate for publication")

limit_path = f"{products}/{other['productId']}/editor"
limit_draft = operator.call(limit_path)
additions = [addition | {"id": None, "spec": f"容量-{index:02d}"} for index in range(1, 30)]
assert operator.call(limit_path, "PUT", edit_body(limit_draft, variants=additions))["version"] == "1"
at_limit = operator.call(limit_path)
assert len(at_limit["variants"]) == 30 and at_limit["nextSku"] is None
assert operator.call(limit_path, "PUT", edit_body(at_limit, variants=[addition]), status=409)["code"] == "CATALOG_SKU_LIMIT"
assert operator.call(limit_path) == at_limit
print("PASS draft SKU limit with no partial change after rejection")

address = buyer.call("/addresses", "POST", {"recipient": "运营编辑验证", "phone": "15500000025", "address": "校验路五号"})
checkout = {"addressId": address["id"], "items": [{"skuId": sku, "quantity": 1}], "removeFromCart": False}
old_order = buyer.call("/orders", "POST", checkout, headers=idem())
assert old_order["totalCents"] == 1300 and old_order["items"][0]["name"] == marker
published = operator.call(path)
assert published["status"] == 1
assert operator.call(path, "PUT", edit_body(published, variants=[addition | {"spec": "新规格"}]), status=409)["code"] == "PRODUCT_NOT_DRAFT"
assert operator.call(path, "PUT", edit_body(published, variants=[variant | {"spec": "改换规格"}]), status=409)["code"] == "CATALOG_SPEC_LOCKED"
new_name = marker + " 已更新"
operator.call(path, "PUT", edit_body(published, name=new_name, brandId=None,
    variants=[{"id": sku, "saleCents": 1400, "listCents": 1600}]))
public_variants = guest.call(f"/catalog/products/{pid}")
assert public_variants[0]["skuId"] == extra_sku and public_variants[0]["priceCents"] == 1350
public = next(row for row in public_variants if row["skuId"] == sku)
assert public["name"] == new_name and public["priceCents"] == 1400 and public["spec"] == "加厚"
operations_query = urlencode({"keyword": marker, "status": 1})
published_products = operator.call(f"{products}/page?{operations_query}")["list"]
assert next(row for row in published_products if row["id"] == pid)["priceCents"] == 1350
assert operator.call(path)["brandId"] is None
old_snapshot = buyer.call("/orders/" + old_order["id"])
assert old_snapshot["totalCents"] == 1300 and old_snapshot["items"][0]["name"] == marker
new_order = buyer.call("/orders", "POST", checkout, headers=idem())
assert new_order["totalCents"] == 1400 and new_order["items"][0]["name"] == new_name
extra_order = buyer.call("/orders", "POST", checkout | {"items": [{"skuId": extra_sku, "quantity": 1}]}, headers=idem())
assert extra_order["totalCents"] == 1350 and extra_order["items"][0]["spec"] == addition["spec"]
for order in (old_order, new_order, extra_order):
    assert buyer.call("/orders/" + order["id"] + "/cancel", "POST")["status"] == 60
buyer.call("/addresses/" + address["id"], "DELETE", status=204)
print("PASS live repricing and minimum sale price, published spec identity and historical order snapshots")
verify_taxonomy(guest, operator, buyer, support)
