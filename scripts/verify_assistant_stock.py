"""Real stock changes must alter the assistant's next recommendation without auto-subscribing."""
from refinement_fixtures import Client, idem
from verify_stock_arrival import make_product


def main():
    buyer, operator = Client(), Client()
    buyer.login("dev-buyer", "DevBuyer-2026!")
    operator.login("dev-operator", "DevOperator-2026!")
    product, cheap, second = make_product(operator, buyer)
    root = "/operations/products/" + product
    balance = root + "/inventory/"
    name = operator.call(root + "/editor")["name"]
    query = {"question": name + " 12 元以内"}

    def ask(body):
        return buyer.call("/assistant/questions", "POST", body, headers=idem())["turn"]

    def exhaust(sku):
        operator.call(balance + sku + "/adjustments", "POST",
                      {"quantity": -1, "availableBefore": 1, "reason": "测试低价款售罄"}, headers=idem())

    try:
        assert ask(query)["answer"]["cards"][0]["skuId"] == cheap
        exhaust(cheap)
        gap = ask(query)
        answer = gap["answer"]
        assert "还差 ¥1.00" in answer["text"] and "缺货" in answer["text"]
        assert [card["skuId"] for card in answer["cards"]] == [cheap]
        assert buyer.call(f"/products/{product}/skus/{cheap}/arrival") == {"available": False, "subscribed": False}
        assert ask({"question": name + " 13 元以内"})["answer"]["cards"][0]["skuId"] == second
        exhaust(second)
        waiting = ask({"question": name})["answer"]
        assert waiting["source"] == "缺货规格"
        assert all("缺货" in card["detail"] for card in waiting["cards"])
        assert len(waiting["cards"]) == 2
        operator.call(balance + cheap + "/restocks", "POST", {"quantity": 1, "reason": "到货复测"}, headers=idem())
        restored = ask(query)["answer"]
        assert restored["cards"][0]["skuId"] == cheap and "缺货" not in restored["text"]
        print("PASS budget-aware sold-out links, no subscription, more expensive alternative and replenishment")
    finally:
        operator.call(root + "/visibility", "PATCH", {"visible": False}, status=204)


if __name__ == "__main__":
    main()
