"""Exercise the shopping assistant on a disposable DEV API without sending any model request."""
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier

from refinement_fixtures import Client, idem, sql

HISTORY = "/assistant/history"
QUESTIONS = "/assistant/questions"


def main(buyer=None):
    anonymous = Client()
    anonymous.call(HISTORY, status=401)
    staff = Client()
    staff.login("dev-operator", "DevOperator-2026!")
    staff.call(HISTORY, status=403)
    if buyer is None:
        buyer = Client()
        buyer.fresh()
    uid = int(buyer.call("/account")["id"])
    empty, headers = buyer.call(HISTORY, with_headers=True)
    assert not empty["items"] and empty["remaining"] == 50
    assert "no-store" in headers["Cache-Control"]
    buyer.call(QUESTIONS, "POST", {"question": " "}, headers=idem(), status=400)
    buyer.call(QUESTIONS, "POST", {"question": "长" * 301}, headers=idem(), status=400)
    key = idem()
    body = {"question": "60 元以内的咖啡"}
    gate = Barrier(2, timeout=6)

    def submit():
        client = Client()
        client.token = buyer.token
        gate.wait()
        return client.call(QUESTIONS, "POST", body, headers=key)

    with ThreadPoolExecutor(2) as pool:
        results = [pool.submit(submit) for _ in range(2)]
        first, second = [task.result() for task in results]
    assert first == second and first["remaining"] == 49
    turn = first["turn"]
    assert turn["question"] == body["question"]
    assert turn["answer"]["source"] == "商城现货"
    cards = turn["answer"]["cards"]
    assert cards and any("咖啡" in card["title"] and "59.00" in card["detail"] for card in cards)
    for card in cards:
        assert card["kind"] == "product-detail"
        variants = buyer.call("/catalog/products/" + card["id"])
        variant, = [v for v in variants if v["skuId"] == card["skuId"]]
        assert variant["available"] and variant["priceCents"] <= 6000
    buyer.call(QUESTIONS, "POST", {**body, "useModel": True}, headers=key, status=409)
    buyer.call(QUESTIONS, "POST", {"question": "我的订单"}, headers=key, status=409)
    print("PASS customer-only, concurrent replay, intent and budget, exact SKU, option conflict")

    feedback = "/assistant/answers/" + turn["id"] + "/rating"
    buyer.call(feedback, "PUT", {"rating": 3}, status=400)
    buyer.call(feedback, "PUT", {"rating": 2}, status=204)
    buyer.call(feedback, "PUT", {"rating": 1}, status=204)
    assert buyer.call(HISTORY)["items"][0]["rating"] == 1
    assert buyer.call(HISTORY + "?before=" + turn["id"])["items"] == []
    assert sql("ai", "SELECT COUNT(*) FROM ai_feedback WHERE user_id=%s", (uid,))[0][0] == 1
    other = Client()
    other.login("dev-buyer", "DevBuyer-2026!")
    other.call(feedback, "PUT", {"rating": 2}, status=404)
    own = other.call(QUESTIONS, "POST", {"question": "我的订单"}, headers=idem())
    other_order = own["turn"]["answer"]["cards"][0]["id"]
    buyer.call(QUESTIONS, "POST", {"question": "订单" + other_order}, headers=idem(), status=404)
    assert buyer.call(HISTORY)["remaining"] == 49
    print("PASS scoped history, feedback update and other customer's order protected")

    def ask(question):
        return buyer.call(QUESTIONS, "POST", {"question": question}, headers=idem())["turn"]

    low = ask("58 元以内的咖啡")
    assert not low["answer"]["cards"] and "还差 ¥1.00" in low["answer"]["text"]
    assert low["answer"]["search"]["nextBudgetCents"] == 5900
    refine = {"question": "预算59.00元", "refineAnswerId": low["id"]}
    other.call(QUESTIONS, "POST", refine, status=404, headers=idem())
    updated = buyer.call(QUESTIONS, "POST", refine, headers=idem())["turn"]
    assert updated["answer"]["search"]["keyword"] == "咖啡"
    assert updated["answer"]["cards"][0]["skuId"] == cards[0]["skuId"]
    print("PASS opt-in budget refinement, shortfall and private context")
    assert ask("我的订单")["answer"]["cards"] == []
    assert ask("检查购物车")["answer"]["cards"][0]["kind"] == "cart"
    assert ask("地址 12345678")["question"] == "隐私问题已隐藏"
    assert "13800000000" not in ask("找杯子 13800000000")["question"]
    contents = sql("ai", "SELECT content_cipher FROM ai_chat_message WHERE user_id=%s", (uid,))
    assert len(contents) == 14
    assert all(b"13800000000" not in blob and "咖啡".encode() not in blob for blob, in contents)
    assert sql("ai", "SELECT COUNT(*) FROM ai_call_log WHERE user_id=%s AND model_code='local-search-v1'", (uid,))[0][0] == 7
    assert sql("ai", "UPDATE ai_daily_quota SET assistant_requests=50 WHERE user_id=%s AND quota_day=UTC_DATE()", (uid,)) == 1
    assert buyer.call(QUESTIONS, "POST", body, headers=idem(), status=429)["code"] == "ASSISTANT_QUOTA"
    assert buyer.call(QUESTIONS, "POST", body, headers=key)["turn"]["id"] == turn["id"]
    assert buyer.call(HISTORY)["remaining"] == 0
    print("PASS local fallback, encrypted/redacted messages, metering and replay at quota")

    snapshot = buyer.call(HISTORY)
    buyer.call(HISTORY + "?latest=" + turn["id"], "DELETE", status=409)
    assert buyer.call(HISTORY) == snapshot
    clear = HISTORY + "?latest=" + snapshot["items"][-1]["id"]
    buyer.call(clear, "DELETE", status=204)
    buyer.call(clear, "DELETE", status=204)
    assert not buyer.call(HISTORY)["items"] and buyer.call(HISTORY)["remaining"] == 0
    assert sql("ai", "SELECT COUNT(*) FROM ai_feedback WHERE user_id=%s", (uid,))[0][0] == 0
    assert sql("ai", "SELECT COUNT(*) FROM ai_chat_message WHERE user_id=%s AND (OCTET_LENGTH(content_cipher)>0 OR request_hash IS NOT NULL)", (uid,))[0][0] == 0
    assert other.call(HISTORY)["items"]
    buyer.call(feedback, "PUT", {"rating": 1}, status=404)
    buyer.call(QUESTIONS, "POST", body, headers=key, status=410)
    print("PASS stale clear rejected, response contents and feedback erased, retries cannot restore them")


if __name__ == "__main__":
    main()
