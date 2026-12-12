"""After-sales checks that share the isolated shipment fixture and its accounts."""
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier
from urllib.parse import urlencode

from refinement_fixtures import Client, idem

APPLICATION = {"reason": "QUALITY", "description": "测试商品外观损坏\n希望客服核实"}


def verify_unpaid(buyer, order_id):
    path = f"/orders/{order_id}/after-sales"
    assert buyer.call(path) == {"claims": {"items": [], "nextCursor": None}, "canSubmit": False}
    rejected = buyer.call(path, "POST", APPLICATION, headers=idem(), status=409)
    assert rejected["code"] == "AFTER_SALE_ORDER_INELIGIBLE"


def parallel_replay(client, path, body, headers=None, method="POST", status=200):
    start = Barrier(2, timeout=5)

    def write():
        session = Client()
        session.token = client.token
        start.wait()
        return session.call(path, method, body, headers=headers, status=status)

    with ThreadPoolExecutor(max_workers=2) as pool:
        first, second = pool.submit(write), pool.submit(write)
        result = first.result()
        assert second.result() == result
    return result


def notices_for(client, order_id):
    notices = client.call("/notifications")
    return [notice for notice in notices if (notice.get("afterSale") or {}).get("orderId") == order_id]


def verify_after_sales(guest, buyer, other, operator, support, order_id, second_order_id):
    order = f"/orders/{order_id}"
    path = order + "/after-sales"
    ops, staff = "/operations/after-sales", "/support/after-sales"
    guest.call(path, status=401)
    other.call(path, status=404)
    other.call(path, "POST", APPLICATION, headers=idem(), status=404)
    buyer.call(ops, status=403)
    support.call(ops, status=403)
    operator.call(staff, status=403)
    before_order = buyer.call(order)
    before_history = buyer.call(order + "/history")
    assert before_order["status"] == 50 and buyer.call(path)["canSubmit"]
    for invalid in ({"reason": "UNKNOWN"}, {"description": "\u200b"}, {"description": "x" * 501}):
        buyer.call(path, "POST", APPLICATION | invalid, headers=idem(), status=400)

    first_key = idem()
    pending = parallel_replay(buyer, path, APPLICATION, first_key)
    claim = pending["id"]
    assert pending["status"] == "PENDING" and pending["reviewNote"] is None
    assert pending["orderId"] == order_id and pending["description"] == APPLICATION["description"]
    assert buyer.call(path) == {"claims": {"items": [pending], "nextCursor": None}, "canSubmit": False}
    other.call(f"{path}/{claim}", status=404)
    buyer.call(f"/orders/{second_order_id}/after-sales/{claim}", status=404)
    clash = buyer.call(path, "POST", APPLICATION | {"description": "修改说明"}, headers=first_key, status=409)
    assert clash["code"] == "AFTER_SALE_REQUEST_CONFLICT"
    duplicate = buyer.call(path, "POST", APPLICATION, headers=idem(), status=409)
    assert duplicate["code"] == "AFTER_SALE_ALREADY_ACTIVE"
    filter_query = urlencode({"status": "PENDING", "orderId": order_id})
    for client, route in ((operator, ops), (support, staff)):
        assert client.call(f"{route}?{filter_query}")["items"] == [pending]
        detail = client.call(f"{route}/{claim}")
        assert [item["status"] for item in detail["timeline"]] == ["PENDING"]
    assert operator.call(ops + "?status=REJECTED&orderId=" + order_id)["items"] == []
    review = {"approved": False, "note": "请补充包装与商品情况"}
    ops_path = f"{ops}/{claim}/review"
    result_note = {"note": "已核对商品并向顾客确认处理结果"}
    assert operator.call(f"{ops}/{claim}/complete", "POST", result_note, status=409)["code"] == "AFTER_SALE_STATE_CHANGED"
    support.call(ops_path, "POST", review, status=403)
    buyer.call(ops_path, "POST", review, status=403)
    other.call(f"{path}/{claim}/withdraw", "POST", status=404)
    withdrawn = buyer.call(f"{path}/{claim}/withdraw", "POST")
    assert withdrawn["status"] == "WITHDRAWN"
    assert buyer.call(f"{path}/{claim}/withdraw", "POST") == withdrawn
    assert operator.call(ops_path, "POST", review, status=409)["code"] == "AFTER_SALE_STATE_CHANGED"
    assert buyer.call(path, "POST", APPLICATION, headers=first_key) == withdrawn
    assert buyer.call(path)["canSubmit"]
    assert notices_for(buyer, order_id) == []
    buyer.call(f"/notifications/after-sale-{claim}-APPROVED/read", "PUT", status=404)

    second_key = idem()
    second = buyer.call(path, "POST", APPLICATION, headers=second_key)
    assert second["id"] != claim
    reject_path = f"{ops}/{second['id']}/review"
    rejected = operator.call(reject_path, "POST", review)
    assert rejected["status"] == "REJECTED" and rejected["reviewNote"] == review["note"]
    assert operator.call(reject_path, "POST", review) == rejected
    assert buyer.call(path, "POST", APPLICATION, headers=second_key) == rejected
    detail = buyer.call(f"{path}/{second['id']}")
    assert [item["status"] for item in detail["timeline"]] == ["PENDING", "REJECTED"]
    assert buyer.call(path)["canSubmit"]
    rejection, = notices_for(buyer, order_id)
    assert rejection["afterSale"] == {"orderId": order_id, "caseId": second["id"], "status": "REJECTED"}
    assert rejection["read"] is False and rejection["createdAt"] == detail["timeline"][1]["time"]

    third = buyer.call(path, "POST", APPLICATION | {"reason": "OTHER"}, headers=idem())
    review_path = f"{ops}/{third['id']}/review"
    approval = {"approved": True, "note": "已受理，运营将跟进"}
    approved = parallel_replay(operator, review_path, approval)
    assert approved["status"] == "APPROVED" and approved["reviewNote"] == approval["note"]
    assert operator.call(review_path, "POST", review, status=409)["code"] == "AFTER_SALE_STATE_CHANGED"
    assert buyer.call(f"{path}/{third['id']}/withdraw", "POST", status=409)["code"] == "AFTER_SALE_STATE_CHANGED"
    assert buyer.call(path, "POST", APPLICATION, headers=idem(), status=409)["code"] == "AFTER_SALE_ALREADY_ACTIVE"
    assert buyer.call(path)["claims"]["items"] == [approved, rejected, withdrawn]
    assert buyer.call(f"{path}?before={third['id']}")["claims"]["items"] == [rejected, withdrawn]
    timeline = support.call(f"{staff}/{third['id']}")["timeline"]
    assert [item["status"] for item in timeline] == ["PENDING", "APPROVED"]
    assert timeline[0]["time"] <= timeline[1]["time"]
    accepted, earlier = notices_for(buyer, order_id)
    assert earlier == rejection and not accepted["read"]
    assert accepted["afterSale"] == {"orderId": order_id, "caseId": third["id"], "status": "APPROVED"}
    assert accepted["createdAt"] == timeline[1]["time"]
    receipt = f"/notifications/{accepted['id']}/read"
    guest.call(receipt, "PUT", status=401)
    for client in (other, operator, support):
        assert notices_for(client, order_id) == []
        client.call(receipt, "PUT", status=404)
    buyer.call(f"/notifications/after-sale-{third['id']}-COMPLETED/read", "PUT", status=404)
    parallel_replay(buyer, receipt, None, method="PUT", status=204)
    assert notices_for(buyer, order_id) == [accepted | {"read": True}, rejection]

    completion_path = f"{ops}/{third['id']}/complete"
    support.call(completion_path, "POST", result_note, status=403)
    buyer.call(completion_path, "POST", result_note, status=403)
    operator.call(completion_path, "POST", {"note": "\u200b"}, status=400)
    assert operator.call(f"{ops}/{second['id']}/complete", "POST", result_note, status=409)["code"] == "AFTER_SALE_STATE_CHANGED"
    completed = parallel_replay(operator, completion_path, result_note)
    assert completed["status"] == "COMPLETED" and completed["completionNote"] == result_note["note"]
    assert completed["reviewNote"] == approval["note"]
    assert operator.call(completion_path, "POST", {"note": "另一份结果"}, status=409)["code"] == "AFTER_SALE_STATE_CHANGED"
    assert operator.call(review_path, "POST", approval) == completed
    complete_query = urlencode({"status": "COMPLETED", "orderId": order_id})
    assert support.call(f"{staff}?{complete_query}")["items"] == [completed]
    assert operator.call(f"{ops}?status=APPROVED&orderId={order_id}")["items"] == []
    detail = buyer.call(f"{path}/{third['id']}")
    assert detail == support.call(f"{staff}/{third['id']}")
    assert [step["status"] for step in detail["timeline"]] == ["PENDING", "APPROVED", "COMPLETED"]
    finished, seen, earlier = notices_for(buyer, order_id)
    assert finished["afterSale"] == {"orderId": order_id, "caseId": third["id"], "status": "COMPLETED"}
    assert not finished["read"] and finished["createdAt"] == detail["timeline"][-1]["time"]
    assert seen == accepted | {"read": True} and earlier == rejection
    assert len({finished["id"], seen["id"], earlier["id"]}) == 3
    buyer.call(f"/notifications/{finished['id']}/read", "PUT", status=204)
    assert notices_for(buyer, order_id) == [finished | {"read": True}, seen, earlier]
    assert notices_for(other, order_id) == []
    print("PASS scoped review and completion notices, replay-safe reads, order links and independent unread state")
    assert buyer.call(path, "POST", APPLICATION, headers=idem(), status=409)["code"] == "AFTER_SALE_ALREADY_ACTIVE"
    assert buyer.call(order) == before_order and buyer.call(order + "/history") == before_history
    print("PASS after-sales eligibility, ownership, staff queue, retries, withdrawal, review history and order isolation")
    print("PASS after-sales completion permission, exact replay, case filters and three-step timeline")
