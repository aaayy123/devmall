"""Check authenticated browsing history in an isolated, disposable DEV environment."""
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier

from refinement_fixtures import Client, sql


ROOT = "/recent-views"
PREF = ROOT + "/preference"


def main(buyer=None, other=None):
    if buyer is None:
        buyer = Client()
        buyer.fresh()
    if other is None:
        other = Client()
        other.login("dev-buyer", "DevBuyer-2026!")
    guest, operator = Client(), Client()
    operator.login("dev-operator", "DevOperator-2026!")
    owner = buyer.call("/account")["id"]
    assert owner != other.call("/account")["id"]
    first, second = buyer.call("/catalog/products?limit=2")["items"]
    products = [(p["id"], p["skuId"]) for p in (first, second)]
    paths = [f"{ROOT}/{product}/skus/{sku}" for product, sku in products]
    for client, status in ((guest, 401), (operator, 403)):
        client.call(ROOT, status=status)
        client.call(paths[0], "PUT", status=status)
        client.call(ROOT, "DELETE", status=status)
    state, headers = buyer.call(ROOT, with_headers=True)
    assert "no-store" in headers["Cache-Control"]
    assert state == {"enabled": True, "items": []}, "Use a fresh disposable buyer."
    buyer.call(PREF, "PUT", {}, status=400)
    buyer.call(f"{ROOT}/0/skus/1", "PUT", status=400)
    buyer.call(f"{ROOT}/{products[0][0]}/skus/{products[1][1]}", "PUT", status=404)
    assert buyer.call(ROOT) == state

    # Ten older entries can outlive their catalog records. Simulate this without seeding fake products.
    with ThreadPoolExecutor(max_workers=2) as pool:
        for number in range(1, 11):
            sql("user", "INSERT INTO user_recent_view(user_id,product_id,sku_id,viewed_at) "
                "VALUES (%s,%s,%s,UTC_TIMESTAMP(6) - INTERVAL %s DAY)", (owner, number, number, number))
        barrier = Barrier(2, timeout=5)

        def visit(path):
            session = Client()
            session.token = buyer.token
            barrier.wait()
            return session.call(path, "PUT")

        results = list(pool.map(visit, paths))
        assert all(len(response["items"]) == 10 for response in results)
    assert sql("user", "SELECT COUNT(*) FROM user_recent_view WHERE user_id=%s", (owner,)) == ((10,),)
    latest = buyer.call(paths[0], "PUT")
    rows = latest["items"]
    assert len(rows) == 10 and all(set(row) == {"productId", "skuId", "viewedAt"} for row in rows)
    assert [(row["productId"], row["skuId"]) for row in rows[:2]] == products
    assert all(row["viewedAt"] > 0 for row in rows)
    assert [row["skuId"] for row in rows[2:]] == [str(n) for n in range(1, 9)]
    assert not any(row["skuId"] == "1" for row in other.call(ROOT)["items"])
    other.call(ROOT + "/1/skus/1", "DELETE")
    assert buyer.call(ROOT) == latest
    paused = buyer.call(PREF, "PUT", {"enabled": False})
    assert not paused["enabled"] and paused["items"] == rows
    assert buyer.call(paths[1], "PUT") == paused
    assert len(buyer.call(ROOT + "/1/skus/1", "DELETE")["items"]) == 9
    assert buyer.call(ROOT, "DELETE") == {"enabled": False, "items": []}
    assert not buyer.call(paths[0], "PUT")["items"]
    assert buyer.call(PREF, "PUT", {"enabled": True}) == state
    assert len(buyer.call(paths[1], "PUT")["items"]) == 1
    assert buyer.call(ROOT, "DELETE") == state
    assert not sql("user", "SELECT sku_id FROM user_recent_view WHERE user_id=%s", (owner,))
    print("PASS recent views: owner, role, SKU, cap, pause, resume, clear")


if __name__ == "__main__":
    main()
