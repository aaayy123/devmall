"""Exercise a real local DEV database and prove an order survives an API restart."""
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen
import argparse
import json
import os
import re
import time
import uuid

import pymysql


def settings(path):
    return dict(row.split("=", 1) for row in path.read_text(encoding="utf-8").splitlines()
                if row and not row.startswith("#") and "=" in row)


def client(base):
    token = ""

    def call(path, method="GET", data=None, status=200, extra=None):
        headers = {"Accept": "application/json"}
        headers.update(extra or {})
        if token:
            headers["Authorization"] = "Bearer " + token
        if data is not None:
            headers["Content-Type"] = "application/json"
        request = Request(base + "/api/v1" + path, method=method, headers=headers,
                          data=json.dumps(data).encode("utf-8") if data is not None else None)
        try:
            response = urlopen(request, timeout=15)
        except HTTPError as err:
            response = err
        with response:
            raw = response.read()
            parsed = json.loads(raw) if raw else None
            assert response.status == status, (method, path, response.status, status, parsed)
            return parsed

    def login(name, password):
        nonlocal token
        token = ""
        reply = call("/auth/login", "POST", {"username": name, "password": password},
                     extra={"X-DevMall-Session": "1"})
        token = reply["accessToken"]
        return reply["account"]

    return call, login


def connect(config, domain):
    assert domain in {"user", "order", "payment"}
    schema = config["DEVMALL_DB_PREFIX"] + "_" + domain
    return pymysql.connect(host="127.0.0.1", port=int(config["DEVMALL_DB_PORT"]),
                           database=schema, user=schema + "_app", charset="utf8mb4",
                           password=config[f"DEVMALL_{domain.upper()}_APP_PASSWORD"], connect_timeout=5)


def verify_database(config, account=None, order=None):
    prefix = config["DEVMALL_DB_PREFIX"]
    with connect(config, "user") as db, db.cursor() as cur:
        cur.execute("SELECT VERSION(),DATABASE(),CURRENT_USER()")
        version, schema, principal = cur.fetchone()
        assert version.startswith("8.") and schema == prefix + "_user"
        assert principal.startswith(schema + "_app@"), principal
        cur.execute("SELECT COUNT(*) FROM user WHERE username IN (%s,%s,%s,%s) AND SUBSTRING(password_hash,1,4) IN (%s,%s,%s)",
                    ("dev-buyer","dev-operator","dev-support","dev-admin","$2a$","$2b$","$2y$"))
        assert cur.fetchone()[0] == 4
        for bad, codes in (
            ("CREATE TEMPORARY TABLE devmall_persistence_permission_probe (id INT)", {1044, 1142, 1227}),
            (f"SELECT order_id FROM {prefix}_order.order_locator LIMIT 1", {1044, 1142}),
        ):
            try:
                cur.execute(bad)
            except pymysql.MySQLError as error:
                assert error.args[0] in codes, error.args[0]
            else:
                raise AssertionError("Application database account exceeded its own schema permissions")
        print(f"PASS MySQL {version}: BCrypt DEV accounts, DDL and cross-schema access denied", flush=True)
    if order is not None:
        with connect(config, "order") as db, db.cursor() as cur:
            cur.execute("SELECT status FROM order_locator WHERE order_id=%s AND user_id=%s", (order, account))
            assert cur.fetchone() == (50,)
        with connect(config, "payment") as db, db.cursor() as cur:
            cur.execute("SELECT captured_amount FROM payment_settlement WHERE order_id=%s", (order,))
            row = cur.fetchone()
            assert row is not None and row[0] > 0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("phase", choices=("prepare", "verify"))
    parser.add_argument("--env-file", type=Path, default=Path(".env"))
    parser.add_argument("--state", type=Path, default=Path(".local/service-delivery/persisted-order.json"))
    parser.add_argument("--base", default="http://127.0.0.1:8080")
    args = parser.parse_args()
    cfg = settings(args.env_file)
    if (os.environ.get("DEVMALL_PERSISTENCE_TEST") != "1" or cfg.get("DEVMALL_DB_MODE") != "dev"
            or cfg.get("DEVMALL_DB_HOST") != "127.0.0.1"
            or not re.fullmatch(r"[a-z][a-z0-9]{1,7}", cfg.get("DEVMALL_DB_PREFIX",""))
            or not re.fullmatch(r"http://127\.0\.0\.1:[0-9]{1,5}", args.base)):
        parser.error("Use an explicitly selected local DEV database and API.")
    buyer, login_buyer = client(args.base)
    account = login_buyer("dev-buyer", "DevBuyer-2026!")
    assert account["role"] == "CUSTOMER"
    if args.phase == "prepare":
        assert not args.state.exists(), "Use a new state file before creating an order"
        verify_database(cfg)
        catalog = buyer("/catalog")
        assert catalog["banners"] and catalog["categories"] and catalog["sandboxPayments"]
        sku = next(p["skuId"] for p in catalog["products"] if p["available"] and p["priceCents"] > 0)
        address = buyer("/addresses", "POST", {"recipient": "持久化测试", "phone":"15500000021", "address":"开发联调持久化验证地址"})
        key = uuid.uuid4().hex
        h = {"Idempotency-Key":key, "X-Request-Nonce":key, "X-Request-Time":str(time.time_ns()//1000000)}
        order = buyer("/orders", "POST", {"addressId":address["id"], "items":[{"skuId":sku,"quantity":1}],
                                        "removeFromCart":False}, extra=h)["id"]
        assert buyer(f"/orders/{order}/pay", "POST")["status"] == 20
        operator, login_ops = client(args.base)
        assert login_ops("dev-operator","DevOperator-2026!")["role"] == "OPERATOR"
        assert operator(f"/operations/orders/{order}/ship", "POST")["status"] == 30
        assert buyer(f"/orders/{order}/receive","POST")["status"] == 50
        buyer("/addresses/" + address["id"], "DELETE", status=204)
        assert buyer(f"/orders/{order}/history")["address"] is not None
        verify_database(cfg, int(account["id"]), int(order))
        args.state.parent.mkdir(parents=True, exist_ok=True)
        with args.state.open("x",encoding="utf-8") as state:
            json.dump({"order":order,"user":account["id"],"prefix":cfg["DEVMALL_DB_PREFIX"]}, state)
        print("PASS local DEV: browse → create order → sandbox payment → shipment → receipt; order",order,flush=True)
    else:
        state=json.loads(args.state.read_text(encoding="utf-8"))
        assert state["user"] == account["id"] and state["prefix"] == cfg["DEVMALL_DB_PREFIX"]
        order = state["order"]
        verify_database(cfg, int(account["id"]), int(order))
        assert buyer(f"/orders/{order}")["status"] == 50
        history = buyer(f"/orders/{order}/history")
        assert history["address"] and history["timeline"][-1]["status"] == 50
        print("PASS persisted after API restart: order, settlement, timeline and encrypted address snapshot",order,flush=True)


if __name__ == "__main__":
    main()
