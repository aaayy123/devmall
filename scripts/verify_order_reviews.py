"""Real purchase, moderation and anonymous review browsing in an isolated self-operated DEV API."""
from uuid import uuid4

from refinement_fixtures import Client, idem
from verify_order_after_sale import parallel_replay


def make_product(operator):
    seed = {"name": "已购评价QA-" + uuid4().hex[:10], "summary": "订单行评价回归", "spec": "原味",
            "categoryId": "820000000000001022", "saleCents": 1200, "listCents": 1500}
    draft = operator.call("/operations/products/drafts", "POST", seed, headers=idem())
    product, original = draft["productId"], draft["skuId"]
    root = f"/operations/products/{product}"
    editor = operator.call(root + "/editor")
    edit = {k: editor[k] for k in ("version", "categoryId", "brandId", "name", "summary")}
    edit["variants"] = [{"spec": "微甜", "saleCents": 1350, "listCents": 1600}]
    operator.call(root + "/editor", "PUT", edit)
    variant = next(row["id"] for row in operator.call(root + "/editor")["variants"] if row["id"] != original)
    for sku in (original, variant):
        operator.call(f"{root}/draft-inventory/{sku}", "POST", {"quantity": 2}, headers=idem())
    operator.call(root + "/publish", "POST", headers=idem())
    return product, original, variant


def main(buyer=None, operator=None, other=None, support=None):
    guest = Client()
    if buyer is None:
        buyer = Client()
        buyer.fresh()
    if other is None:
        other = Client()
        other.fresh()
    if operator is None:
        operator = Client()
        operator.login("dev-operator", "DevOperator-2026!")
    if support is None:
        support = Client()
        support.login("dev-support", "DevSupport-2026!")

    product, original, variant = make_product(operator)
    public = f"/catalog/products/{product}/reviews"
    queue = "/operations/reviews"
    address = buyer.call("/addresses", "POST", {"recipient": "评价验证", "phone": "15500000127", "address": "验证路七号"})
    empty = {"items": [], "nextCursor": None, "total": 0, "average": 0, "counts": [0] * 5}
    draft = {"rating": 5, "content": "  包装完好，\n口感清爽。  "}

    def purchase(items):
        checkout = {"addressId": address["id"], "items": items, "removeFromCart": False}
        order_id = buyer.call("/orders", "POST", checkout, headers=idem())["id"]
        root = "/orders/" + order_id
        path = root + "/reviews/" + items[0]["skuId"]
        assert buyer.call(path, "PUT", draft, status=409)["code"] == "ORDER_REVIEW_INELIGIBLE"
        assert buyer.call(root + "/pay", "POST")["status"] == 20
        assert operator.call("/operations" + root + "/ship", "POST")["status"] == 30
        buyer.call(path, "PUT", draft, status=409)
        assert buyer.call(root + "/receive", "POST")["status"] == 50
        return order_id, root + "/reviews"

    try:
        assert guest.call(public) == empty
        guest.call(public + "?sku=1", status=404)
        guest.call(public + "?rating=0", status=400)
        guest.call(public + "?before=-1", status=400)
        order, root = purchase([{"skuId": original, "quantity": 2}, {"skuId": variant, "quantity": 1}])
        first_path, second_path = root + "/" + original, root + "/" + variant
        for client, status in ((guest, 401), (other, 404), (operator, 403), (support, 403)):
            client.call(root, status=status)
            client.call(first_path, "PUT", draft, status=status)
        buyer.call(root + "/1", "PUT", draft, status=404)
        for invalid in ({"rating": 0}, {"rating": 6}, {"rating": 1.5}, {"content": "\u200b"},
                        {"content": "测" * 501}, {"approved": True}, {"userId": "99"}, {"productId": "1"}):
            buyer.call(first_path, "PUT", draft | invalid, status=400)
        assert buyer.call(root) == []
        first = parallel_replay(buyer, first_path, draft, method="PUT")
        assert first["content"] == draft["content"].strip() and first["status"] == "PENDING"
        assert (first["orderId"], first["productId"], first["skuId"], first["spec"]) == (order, product, original, "原味")
        assert buyer.call(first_path, "PUT", draft | {"rating": 4}, status=409)["code"] == "ORDER_REVIEW_EXISTS"
        second = buyer.call(second_path, "PUT", {"rating": 1, "content": "不应公开的评价"})
        mine, headers = buyer.call(root, with_headers=True)
        assert headers.get("Cache-Control") == "no-store" and mine == [second, first]
        assert guest.call(public) == empty
        print("PASS paid and completed order ownership, exact line, normalized content and concurrent PUT replay")

        approve = {"approved": True, "note": "仅审核和订单本人可见"}
        reject = {"approved": False, "note": "包含个人信息"}
        decision = f"{queue}/{first['id']}/decision"
        rejection = f"{queue}/{second['id']}/decision"
        for client, status in ((guest, 401), (buyer, 403), (support, 403)):
            client.call(queue, status=status)
            client.call(decision, "PUT", approve, status=status)
        operator.call(queue + "?status=UNKNOWN", status=400)
        operator.call(queue + "/1/decision", "PUT", approve, status=404)
        pending = queue + "?orderId=" + order
        assert operator.call(pending)["items"] == [second, first]
        assert operator.call(pending + "&before=" + second["id"])["items"] == [first]
        operator.call(rejection, "PUT", {"approved": False}, status=400)
        operator.call(rejection, "PUT", reject | {"note": "\u200b"}, status=400)
        rejected = parallel_replay(operator, rejection, reject, method="PUT")
        assert rejected["status"] == "REJECTED" and rejected["note"] == reject["note"]
        assert guest.call(public) == empty
        accepted = parallel_replay(operator, decision, approve, method="PUT")
        assert accepted["status"] == "APPROVED" and accepted["reviewedAt"]
        assert operator.call(decision, "PUT", reject, status=409)["code"] == "ORDER_REVIEW_DECIDED"
        assert operator.call(decision, "PUT", approve | {"note": "改写结果"}, status=409)["code"] == "ORDER_REVIEW_DECIDED"
        assert operator.call(pending)["items"] == []
        assert operator.call(pending + "&status=REJECTED")["items"] == [rejected]
        assert operator.call(pending + "&status=APPROVED")["items"] == [accepted]
        assert buyer.call(root) == [rejected, accepted]
        assert buyer.call(first_path, "PUT", draft) == accepted
        other.call(root, status=404)
        first_page = guest.call(public)
        visible, = first_page["items"]
        assert visible == {key: first[key] for key in ("id", "skuId", "spec", "rating", "content", "createdAt")}
        assert first_page["counts"] == [0, 0, 0, 0, 1] and first_page["average"] == 5
        assert guest.call(public + "?sku=" + variant) == empty
        print("PASS moderation permissions, decisions, immutable retries and no private fields in public responses")

        _, another = purchase([{"skuId": variant, "quantity": 1}])
        purchase_review = buyer.call(another + "/" + variant, "PUT", {"rating": 3, "content": "微甜款口味适中"})
        operator.call(f"{queue}/{purchase_review['id']}/decision", "PUT", {"approved": True})
        page = guest.call(public)
        assert page["total"] == 2 and page["average"] == 4 and page["counts"] == [0, 0, 1, 0, 1]
        assert [item["skuId"] for item in page["items"]] == [variant, original]
        assert guest.call(public + "?sku=" + original) == first_page
        assert guest.call(public + "?sku=" + variant)["counts"] == [0, 0, 1, 0, 0]
        assert guest.call(public + "?before=" + purchase_review["id"])["items"] == [visible]
        filtered = guest.call(public + "?rating=5")
        assert filtered["items"] == [visible] and filtered["counts"] == page["counts"]
        assert guest.call(public + "?sku=" + original + "&rating=3")["items"] == []
        print("PASS repeat purchase, SKU and star filters, distribution, cursor and independent order lines")
    finally:
        operator.call(f"/operations/products/{product}/visibility", "PATCH", {"visible": False}, status=204)
        buyer.call("/addresses/" + address["id"], "DELETE", status=204)
    guest.call(public, status=404)
    assert buyer.call(root) == [rejected, accepted]
    print("PASS delisted product is hidden while the buyer retains purchase review history")


if __name__ == "__main__":
    main()
