"""Check operator publication, assistant citation invalidation and drafts on a disposable DEV store."""
from uuid import uuid4

from refinement_fixtures import Client, idem, sql

GUIDE = "/operations/assistant/guides/INVOICE"
FEEDBACK = "/operations/assistant/feedback"
ASK = "/assistant/questions"
QUESTION = {"question": "怎么开发票？"}
CHAT = "/shop-chat/820000000000000002"


def main():
    buyer, support, operator = Client(), Client(), Client()
    buyer.login("dev-buyer", "DevBuyer-2026!")
    support.login("dev-support", "DevSupport-2026!")
    operator.login("dev-operator", "DevOperator-2026!")
    for client in (buyer, support):
        client.call(GUIDE, status=403)
        client.call(FEEDBACK, status=403)
    operator.call(FEEDBACK + "?days=0", status=400)
    initial, headers = operator.call(GUIDE, with_headers=True)
    assert "no-store" in headers["Cache-Control"]
    if initial.get("published"):
        raise RuntimeError("Use a clean DEV fixture without a published invoice guide")
    version = initial["history"][0]["version"] if initial["history"] else 0
    text = "测试说明，仅用于核对开票流程。" + uuid4().hex[:8]
    draft = {"version": version, "title": "开票流程", "body": text, "action": "DRAFT"}
    operator.call(GUIDE, "PUT", {**draft, "title": " "}, status=400)
    first = operator.call(GUIDE, "PUT", draft)
    assert not first["published"] and first["history"][0]["version"] == version + 1
    assert operator.call(GUIDE, "PUT", draft) == first
    operator.call(GUIDE, "PUT", {**draft, "body": "并发改写"}, status=409)
    assert "尚未发布" in buyer.call(ASK, "POST", QUESTION, headers=idem())["turn"]["answer"]["text"]
    release = {"version": version + 1, "action": "PUBLISH"}
    operator.call(GUIDE, "PUT", {**release, "body": "跳过草稿"}, status=400)
    published = operator.call(GUIDE, "PUT", release)
    assert operator.call(GUIDE, "PUT", release) == published
    key = idem()
    result = buyer.call(ASK, "POST", QUESTION, headers=key)["turn"]
    answer = result["answer"]
    assert answer["text"] == text and answer["citation"]["version"] == version + 2
    assert "actorId" not in str(answer)
    print("PASS private drafts, scoped publication, optimistic retry and dated source")

    def total():
        rows = operator.call(FEEDBACK + "?days=7")
        assert all(set(row) == {"rating", "reason", "total"} for row in rows)
        return sum(row["total"] for row in rows if row.get("reason") == "OUTDATED")

    baseline = total()
    feedback = "/assistant/answers/" + result["id"] + "/rating"
    buyer.call(feedback, "PUT", {"rating": 1, "reason": "OUTDATED"}, status=400)
    for _ in range(2):
        buyer.call(feedback, "PUT", {"rating": 2, "reason": "OUTDATED"}, status=204)
    assert total() == baseline + 1
    assert buyer.call("/assistant/history")["items"][-1]["reason"] == "OUTDATED"
    buyer.call(feedback, "PUT", {"rating": 1}, status=204)
    assert total() == baseline
    print("PASS optional reason, feedback replacement and aggregate-only reporting")

    message = "想开发票 " + uuid4().hex[:7]
    before = buyer.call(CHAT, "POST", {"text": message, "requestId": uuid4().hex})
    thread = next(t for t in support.call("/support/chat") if t["messages"][-1]["text"] == message)
    path = "/support/chat/" + thread["id"] + "/suggestion"
    operator.call(path, status=403)
    buyer.call(path, status=403)
    proposed = support.call(path)
    assert proposed["messageId"] == before[-1]["id"] and text in proposed["text"]
    assert buyer.call(CHAT) == before
    updated = operator.call(GUIDE, "PUT", {**draft, "version": version + 2, "body": "修订稿"})
    assert updated["published"]["body"] == text
    assert support.call(path)["text"] == proposed["text"]
    operator.call(GUIDE, "PUT", {"version": version + 3, "action": "PUBLISH"})
    assert "修订稿" in support.call(path)["text"]
    assert buyer.call(ASK, "POST", QUESTION, headers=idem())["turn"]["answer"]["text"] == "修订稿"
    assert "失效" in buyer.call(ASK, "POST", QUESTION, headers=key)["turn"]["answer"]["source"]
    operator.call(GUIDE, "PUT", {"version": version + 4, "action": "WITHDRAW"})
    assert support.call(path).get("source") is None
    assert "尚未发布" in buyer.call(ASK, "POST", QUESTION, headers=idem())["turn"]["answer"]["text"]
    history = buyer.call("/assistant/history")["items"]
    assert all(text not in str(item) and "修订稿" not in str(item) for item in history)
    support.call("/support/chat/" + thread["id"], "POST", {"text": "人工核对完毕", "requestId": uuid4().hex})
    support.call(path, status=409)
    assert sql("ai", "SELECT MAX(revision) FROM ai_guide_revision WHERE document_id=%s",
               (int(answer["citation"]["documentId"]),))[0][0] == version + 5
    print("PASS no automatic reply, new publication, withdrawn sources hidden on history and replay")


if __name__ == "__main__":
    main()
