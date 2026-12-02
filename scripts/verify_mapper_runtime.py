"""Verify the XML-backed account, message and catalog endpoints in isolated refdev."""
import time
import uuid
from urllib.parse import urlencode

from refinement_fixtures import Client, sql


def cookie(client):
    return next(c.value for handler in client.opener.handlers if hasattr(handler, "cookiejar")
                for c in handler.cookiejar if c.name == "dm_refresh")


def test_session_mapping(owner, account):
    old = cookie(owner)
    rotated = owner.call("/auth/refresh", "POST", session=True)
    assert cookie(owner) != old
    owner.token = rotated["accessToken"]
    assert owner.call("/account")["id"] == account["id"]
    replay = Client()
    replay.call("/auth/refresh", "POST", session=True, status=401, headers={"Cookie": "dm_refresh="+old})
    owner.call("/account", status=401)
    owner.login(account["username"], "Local-Dev-Pass123!")
    owner.call("/account/password", "POST", {
        "currentPassword": "Local-Dev-Pass123!",
        "newPassword": "Local-Dev-Updated-284!",
    }, status=204, session=True)
    owner.call("/account", status=401)
    owner.login(account["username"], "Local-Dev-Updated-284!")
    owner.call("/auth/logout", "POST", status=204, session=True)
    owner.call("/account", status=401)
    print("PASS XML account: refresh rotation, reuse revocation, password change and logout")


def test_message_mapping(owner, other, account, product):
    path = "/shop-chat/"+product["shopId"]
    message = {"text": "Mapper XML 商品咨询", "productId": product["id"], "requestId": uuid.uuid4().hex}
    for _ in range(2):
        result = owner.call(path, "POST", message)
        assert [row["productId"] for row in result if row["text"] == message["text"]] == [product["id"]]
    assert other.call(path) == []
    favorite = "/favorites/"+product["id"]
    owner.call(favorite, "PUT", status=204)
    assert product["id"] in owner.call("/favorites")
    assert product["id"] not in other.call("/favorites")
    owner.call(favorite, "DELETE", status=204)
    assert product["id"] not in owner.call("/favorites")
    notice = 910400000000000000 + time.time_ns() % 100000000000
    sql("message", "INSERT INTO notification(id,user_id,event_key,type,title,content) VALUES(%s,%s,%s,3,%s,%s)",
        (notice, int(account["id"]), uuid.uuid4().hex, "Mapper 验证", "仅所属顾客可见"))
    try:
        assert owner.call("/notifications")[0]["read"] is False
        assert other.call("/notifications") == []
        route = f"/notifications/{notice}/read"
        other.call(route, "PUT", status=404)
        owner.call(route, "PUT", status=204)
        assert owner.call("/notifications")[0]["read"] is True
    finally:
        sql("message", "DELETE FROM notification WHERE id=%s AND user_id=%s", (notice, int(account["id"])))
    print("PASS XML message: product chat deduplication, favorites isolation and notification ownership")


def test_catalog_mapping(guest):
    catalog = guest.call("/catalog")
    assert catalog["banners"] and catalog["brands"] and catalog["categories"]
    assert guest.call("/search/hot")
    assert guest.call("/flash-sales")
    query = urlencode({"q": "不存在的 O'Reilly <新品>", "sort": "price_desc", "limit": 5})
    assert guest.call("/catalog/products?"+query)["items"] == []
    print("PASS XML catalog: homepage, hot search, promotion and literal keyword binding")
    return next(item for item in catalog["products"] if item["available"])


if __name__ == "__main__":
    guest, owner, other = (Client() for _ in range(3))
    product = test_catalog_mapping(guest)
    account = owner.fresh()
    other.fresh()
    test_message_mapping(owner, other, account, product)
    test_session_mapping(owner, account)
