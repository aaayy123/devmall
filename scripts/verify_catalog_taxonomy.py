"""Verify operations taxonomy changes in an isolated self-operated DEV API."""
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier
from urllib.parse import urlencode
from uuid import uuid4

from refinement_fixtures import Client, idem


def edit_fields(view, **changes):
    return {key: view[key] for key in ("version", "categoryId", "brandId", "name", "summary")} | {"variants": []} | changes


def change_active(operator, endpoint, item, active, **changes):
    return operator.call(f"{endpoint}/{item['id']}", "PUT", {
        "name": item["name"], "version": item["version"], "sortNo": item["sortNo"], "active": active,
    } | changes)


def run(guest, operator, buyer, support):
    base = "/operations/taxonomy"
    categories, brands, options = (base + "/" + route for route in ("categories", "brands", "options"))
    marker = "分类品牌QA-" + uuid4().hex[:10]
    for client, status in ((guest, 401), (buyer, 403), (support, 403)):
        client.call(options, status=status)
        client.call(brands, "POST", {"name": marker}, status=status)

    original_options = operator.call(options)
    parent = next(c for c in original_options["categories"] if c["parentId"] is None)
    original_category = next(c for c in original_options["categories"] if c["parentId"] is not None)
    request = {"name": marker, "parentId": parent["id"], "sortNo": 15}
    invalid_parent = operator.call(categories, "POST", request | {"parentId": original_category["id"]}, status=400)
    assert invalid_parent["code"] == "TAXONOMY_INVALID_PARENT"
    read_only = operator.call(f"{categories}/{parent['id']}", "PUT",
                              {"version": "0", "name": marker, "sortNo": 0, "active": True}, status=400)
    assert read_only["code"] == "TAXONOMY_ROOT_READ_ONLY"

    barrier = Barrier(2, timeout=5)

    def create_category():
        client = Client()
        client.token = operator.token
        barrier.wait()
        try:
            return client.call(categories, "POST", request, status=201)
        except AssertionError as failure:
            details = failure.args[0]
            assert details[2] == 409 and details[4]["code"] == "TAXONOMY_DUPLICATE_NAME", details
            return None

    with ThreadPoolExecutor(max_workers=2) as pool:
        results = [result for result in pool.map(lambda _: create_category(), range(2)) if result]
    assert len(results) == 1
    category, = results
    assert category["name"] == marker and category["sortNo"] == 15 and category["version"] == "0"
    brand = operator.call(brands, "POST", {"name": marker}, status=201)
    assert operator.call(brands, "POST", {"name": marker.lower()}, status=409)["code"] == "TAXONOMY_DUPLICATE_NAME"
    brand = change_active(operator, brands, brand, True, name=marker + " 品牌")
    assert brand["version"] == "1"
    brand_history = f"{brands}/{brand['id']}/history"
    guest.call(brand_history, status=401)
    buyer.call(brand_history, status=403)
    support.call(brand_history, status=403)
    operator.call(f"{categories}/{brand['id']}/history", status=404)
    stale = operator.call(f"{brands}/{brand['id']}", "PUT", {"name": marker, "active": False, "version": "0"}, status=409)
    assert stale["code"] == "TAXONOMY_CHANGED"
    assert operator.call(f"{categories}?" + urlencode({"after": str(int(category["id"]) - 1), "keyword": marker})) == {
        "items": [category], "next": None,
    }
    active = operator.call(options)
    assert {"id": category["id"], "label": marker, "parentId": parent["id"]} in active["categories"]
    assert {"id": brand["id"], "name": brand["name"]} in active["brands"]
    print("PASS taxonomy access, hierarchy, concurrent uniqueness, versions and active choices")

    products = "/operations/products"
    drafts = products + "/drafts"
    seed = {"categoryId": category["id"], "name": marker + " 商品", "summary": "分类品牌测试", "spec": "标准",
            "saleCents": 900, "listCents": 1000}
    creation = idem()
    branded = seed | {"brandId": brand["id"]}
    product = operator.call(drafts, "POST", branded, headers=creation)
    pid, sku = product["productId"], product["skuId"]
    root = f"{products}/{pid}"
    editor = root + "/editor"
    assert operator.call(editor)["brandId"] == brand["id"]
    mismatch = operator.call(drafts, "POST", seed, headers=creation, status=409)
    assert mismatch["code"] == "DRAFT_REQUEST_CONFLICT"
    operator.call(root + "/draft-inventory/" + sku, "POST", {"quantity": 2}, headers=idem())
    operator.call(root + "/publish", "POST", headers=idem())
    address = buyer.call("/addresses", "POST", {"recipient": "词条验证", "phone": "15500000131", "address": "验证路十三号"})
    order = buyer.call("/orders", "POST", {"addressId": address["id"], "items": [{"skuId": sku, "quantity": 1}],
                                          "removeFromCart": False}, headers=idem())
    category = change_active(operator, categories, category, False)
    brand = change_active(operator, brands, brand, False)
    assert operator.call(drafts, "POST", branded, headers=creation) == product
    for data in (operator.call(options), guest.call("/catalog")):
        assert category["id"] not in {value["id"] for value in data["categories"]}
        assert brand["id"] not in {value["id"] for value in data["brands"]}
    page_path = products + "/page?"
    linked = ({"categoryId": category["id"]}, {"brandId": brand["id"]},
              {"categoryId": category["id"], "brandId": brand["id"], "keyword": marker, "status": 1})
    for filters in linked:
        page = operator.call(page_path + urlencode(filters))
        assert page["total"] == 1 and [row["id"] for row in page["list"]] == [pid]
    assert operator.call(page_path + urlencode({"categoryId": original_category["id"], "brandId": brand["id"]}))["total"] == 0
    invalid = operator.call(page_path + "brandId=0", status=400)
    assert invalid["code"] == "INVALID_ID"
    support.call(page_path + urlencode(linked[1]), status=403)
    assert guest.call("/catalog/products/" + pid)[0]["name"] == seed["name"]
    view = operator.call(editor)
    assert (view["categoryId"], view["brandId"]) == (category["id"], brand["id"])
    operator.call(editor, "PUT", edit_fields(view, summary="保留原关联时仍可编辑"))
    historical = buyer.call("/orders/" + order["id"])
    assert historical["items"][0]["name"] == seed["name"] and historical["totalCents"] == 900
    error = operator.call(drafts, "POST", seed | {"name": marker + " 新草稿"}, headers=idem(), status=400)
    assert error["code"] == "INVALID_DRAFT_CATEGORY"
    other_draft = seed | {"categoryId": original_category["id"], "name": marker + " 隔离"}
    retry = idem()
    unavailable = operator.call(drafts, "POST", other_draft | {"brandId": brand["id"]}, headers=retry, status=400)
    assert unavailable["code"] == "INVALID_DRAFT_CLASSIFICATION"
    other = operator.call(drafts, "POST", other_draft | {"brandId": None}, headers=retry)
    other_editor = f"{products}/{other['productId']}/editor"
    other_view = operator.call(other_editor)
    for restriction, body in (("INVALID_CATALOG_CATEGORY", {"categoryId": category["id"]}),
                              ("INVALID_CATALOG_BRAND", {"brandId": brand["id"]})):
        response = operator.call(other_editor, "PUT", edit_fields(other_view, **body), status=400)
        assert response["code"] == restriction
    brand = change_active(operator, brands, brand, True)
    category = change_active(operator, categories, category, True, sortNo=25)
    reopened = operator.call(other_editor, "PUT", edit_fields(other_view, categoryId=category["id"], brandId=brand["id"]))
    assert reopened["version"] == "1" and category["sortNo"] == 25
    revisions = operator.call(brand_history)
    assert revisions["next"] is None
    entries = revisions["entries"]
    assert [(entry["version"], entry["name"], entry["active"]) for entry in entries] == [
        ("3", brand["name"], True), ("2", brand["name"], False), ("1", brand["name"], True), ("0", marker, True),
    ]
    assert all(entry["createdAt"] > 0 and entry["actorId"].isdigit() for entry in entries)
    assert operator.call(brand_history + "?before=2")["entries"] == entries[2:]
    assert operator.call(brand_history + "?before=0")["entries"] == []
    assert operator.call(f"{categories}/{category['id']}/history")["entries"][0]["sortNo"] == 25
    change_active(operator, brands, brand, False)
    change_active(operator, categories, category, False)
    buyer.call(f"/orders/{order['id']}/cancel", "POST")
    buyer.call("/addresses/" + address["id"], "DELETE", status=204)
    print("PASS disabled taxonomy preserves products and orders, blocks reassignment, and can reopen")
    print("PASS draft brand creation, stored replay after deactivation, and unbranded compatibility")
    print("PASS scoped taxonomy history preserves names, status, actor, timestamps and revision order")
    print("PASS operations finds linked products for disabled categories and brands with scoped filters")


if __name__ == "__main__":
    guest, operator, buyer, support = (Client() for _ in range(4))
    operator.login("dev-operator", "DevOperator-2026!")
    buyer.login("dev-buyer", "DevBuyer-2026!")
    support.login("dev-support", "DevSupport-2026!")
    run(guest, operator, buyer, support)
