"""MySQL constraints, scoped data access and concurrent transaction contract tests."""
import argparse
import os
from pathlib import Path
import re
import threading
from concurrent.futures import ThreadPoolExecutor

import pymysql

ENV = os.environ
MODE = ENV["DEVMALL_DB_MODE"]
PREFIX = ENV["DEVMALL_DB_PREFIX"]
ROOT = Path(__file__).resolve().parents[1]
DOMAINS = (ROOT/"deploy/db/domains.txt").read_text().split()
if (MODE, PREFIX) not in {("dev", "stage2d"), ("prod", "stage2p")}:
    raise SystemExit("Use the isolated stage2d/stage2p scratch schemas; never use a live database.")
BUYER, OTHER = 810000000000000001, 810000000000000002

def connect(domain=None, role="app"):
    name = f"{PREFIX}_{domain}" if domain else None
    user = ENV.get("DEVMALL_DB_ADMIN_USER", "root") if role == "admin" else f"{name}_{role}"
    secret = ENV["MYSQL_ROOT_PASSWORD"] if role == "admin" else ENV[f"DEVMALL_{domain.upper()}_{role.upper()}_PASSWORD"]
    return pymysql.connect(host=ENV["DEVMALL_DB_HOST"], port=int(ENV["DEVMALL_DB_PORT"]),
                           user=user, password=secret, database=name, charset="utf8mb4",
                           connect_timeout=8, read_timeout=30, write_timeout=30, autocommit=True)

def q(db, sql, args=()):
    with db.cursor() as c:
        count = c.execute(sql, args)
        return c.fetchall() if c.description else count

def rejects(call, *errors):
    try:
        call()
    except pymysql.MySQLError as e:
        assert e.args[0] in errors, e
    else:
        raise AssertionError("Unexpected SQL success")

def expected_history(domain, mode):
    config = ROOT/"server"/f"devmall-{domain}-service"/"src/main/resources/db"
    paths = list((config/"migration").glob("V*.sql"))
    if mode == "dev":
        paths += list((config/"seed/dev").glob("V*.sql"))
    versions = sorted(int(p.stem.split("__", 1)[0][1:]) for p in paths)
    return tuple((str(v), 1) for v in versions)


def test_history_and_accounts():
    for d in DOMAINS:
        with connect(d, "migrator") as db:
            rows = q(db, "SELECT version,success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank")
            assert rows == expected_history(d, MODE), (d, rows)
    with connect("user") as db:
        rejects(lambda: q(db, "SELECT * FROM flyway_schema_history"), 1142)
        rejects(lambda: q(db, "CREATE TABLE stage2_forbidden(id INT)"), 1142)
        rejects(lambda: q(db, f"SELECT * FROM {PREFIX}_product.product"), 1044, 1142)
        rejects(lambda: q(db, "DELETE FROM admin_audit_log WHERE 1=0"), 1142)
    with connect("user", "migrator") as db:
        rejects(lambda: q(db, f"SELECT * FROM {PREFIX}_product.product"), 1044, 1142)
    with connect("product") as db:
        assert q(db, "SELECT COUNT(*) FROM catalog_draft_command") == ((0,),)
        rejects(lambda: q(db, "UPDATE catalog_draft_command SET request_hash=request_hash WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM catalog_draft_command WHERE 1=0"), 1142)
        assert q(db, "SELECT COUNT(*) FROM catalog_publication") == ((0,),)
        rejects(lambda: q(db, "UPDATE catalog_publication SET sku_count=sku_count WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM catalog_publication WHERE 1=0"), 1142)
        assert q(db, "SELECT COUNT(*) FROM catalog_edit") == ((0,),)
        rejects(lambda: q(db, "UPDATE catalog_edit SET metadata_changed=metadata_changed WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM catalog_edit WHERE 1=0"), 1142)
        assert q(db, "SELECT COUNT(*) FROM catalog_taxonomy_audit") == ((0,),)
        rejects(lambda: q(db, "UPDATE catalog_taxonomy_audit SET name=name WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM catalog_taxonomy_audit WHERE 1=0"), 1142)
    with connect("stock") as db:
        assert q(db, "SELECT COUNT(*) FROM stock_initialization") == ((0,),)
        rejects(lambda: q(db, "UPDATE stock_initialization SET initial_qty=initial_qty WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM stock_initialization WHERE 1=0"), 1142)
        assert q(db, "SELECT COUNT(*) FROM stock_restock") == ((0,),)
        rejects(lambda: q(db, "UPDATE stock_restock SET quantity=quantity WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM stock_restock WHERE 1=0"), 1142)
        assert q(db, "SELECT COUNT(*) FROM stock_adjustment") == ((0,),)
        assert q(db, "SELECT COUNT(*) FROM stock_arrival_subscription") == ((0,),)
        rejects(lambda: q(db, "UPDATE stock_adjustment SET reason=reason WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM stock_adjustment WHERE 1=0"), 1142)
    with connect("order") as db:
        assert q(db, "SELECT COUNT(*) FROM order_shipment") == ((0,),)
        rejects(lambda: q(db, "UPDATE order_shipment SET carrier=carrier WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM order_shipment WHERE 1=0"), 1142)
        assert q(db, "SELECT COUNT(*) FROM order_after_sale_event") == ((0,),)
        rejects(lambda: q(db, "UPDATE order_after_sale_event SET status=status WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM order_after_sale_event WHERE 1=0"), 1142)
        assert q(db, "SELECT COUNT(*) FROM order_after_sale_completion") == ((0,),)
        rejects(lambda: q(db, "UPDATE order_after_sale_completion SET note=note WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM order_after_sale_completion WHERE 1=0"), 1142)
        assert q(db, "SELECT COUNT(*) FROM order_after_sale_notice_read") == ((0,),)
        rejects(lambda: q(db, "UPDATE order_after_sale_notice_read SET read_at=read_at WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM order_after_sale_notice_read WHERE 1=0"), 1142)
        for table in ("order_review", "order_review_decision"):
            assert q(db, f"SELECT COUNT(*) FROM {table}") == ((0,),)
            rejects(lambda: q(db, f"UPDATE {table} SET create_time=create_time WHERE 1=0"), 1142)
            rejects(lambda: q(db, f"DELETE FROM {table} WHERE 1=0"), 1142)
    with connect("ai") as db:
        assert q(db, "SELECT COUNT(*) FROM ai_guide_revision") == ((0,),)
        rejects(lambda: q(db, "UPDATE ai_guide_revision SET title=title WHERE 1=0"), 1142)
        rejects(lambda: q(db, "DELETE FROM ai_guide_revision WHERE 1=0"), 1142)
    with connect("user") as db:
        assert q(db, "SELECT COUNT(*) FROM user_recent_view") == ((0,),)
        assert q(db, "SELECT COUNT(*) FROM user_recent_preference") == ((0,),)
    assert re.fullmatch(r"8\.0\..*", str(server_version()))

def server_version():
    with connect(role="admin") as db:
        return q(db, "SELECT VERSION()")[0][0]

def test_seed_and_scoped_sql():
    with connect("user") as db:
        rows = q(db, "SELECT username,password_hash FROM user ORDER BY username")
        if MODE == "dev":
            assert [x[0] for x in rows] == ["dev-admin", "dev-buyer", "dev-merchant", "dev-operator", "dev-support"]
            assert all(re.fullmatch(r"\$2[aby]\$12\$[./A-Za-z0-9]{53}", x[1]) for x in rows)
            assert len(q(db, "SELECT user_id FROM user_role")) == 5
        else:
            assert rows == ()
        assert not q(db, "SELECT id FROM user WHERE username=%s", ("' emoji 🛒",))
    with connect("product") as db:
        for tab, amount in (("category", 9), ("product", 6), ("product_sku", 7), ("banner", 3), ("product_image", 6)):
            assert q(db, f"SELECT COUNT(*) FROM {tab}")[0][0] == (amount if MODE == "dev" else 0), tab
        assert q(db, "SELECT shop_id FROM storefront_config") == (((820000000000000002,),) if MODE == "dev" else ())
    with connect("promotion") as db:
        events = q(db, "SELECT COUNT(*) FROM flash_sale_session WHERE starts_at <= UTC_TIMESTAMP(3) AND ends_at > UTC_TIMESTAMP(3)")
        assert events[0][0] == (1 if MODE == "dev" else 0)
    if MODE == "dev":
        with connect("cart") as db:
            cart_id = 840000000000000001
            assert q(db, "SELECT id FROM cart_item WHERE user_id=%s AND id=%s", (BUYER, cart_id)) == ((cart_id,),)
            assert not q(db, "SELECT id FROM cart_item WHERE user_id=%s AND id=%s", (OTHER, cart_id))
            assert not q(db, "UPDATE cart_item SET quantity=3 WHERE user_id=%s AND id=%s", (OTHER, cart_id))
            for bad_qty in (0, -1, 100):
                rejects(lambda: q(db, "UPDATE cart_item SET quantity=%s WHERE user_id=%s AND id=%s",
                                  (bad_qty, BUYER, cart_id)), 3819)
        with connect("message") as db:
            conv = 890000000000000002
            stmt = "SELECT c.id FROM chat_conversation c JOIN chat_member m ON m.conversation_id=c.id WHERE c.id=%s AND m.user_id=%s AND m.status=1 AND c.is_deleted=0"
            assert q(db, stmt, (conv, BUYER)) == ((conv,),)
            assert q(db, stmt, (conv, OTHER)) == ((conv,),)
            assert not q(db, stmt, (conv, 810000000000000003))

def test_constraints_and_shards():
    with connect("order") as db:
        for i in range(8):
            for base in ("order", "order_item", "order_status_log", "order_address_snapshot"):
                assert q(db, f"SELECT COUNT(*) FROM {base}_{i:02d}") == ((0,),)
        rejects(lambda: q(db, "INSERT INTO order_locator(order_id,user_id,shop_id,shard_no,status) VALUES(96,1,1,7,10)"), 3819)
        for shard in ("00", "07"):
            rejects(lambda: q(db, f"INSERT INTO order_item_{shard}(id,order_id,user_id,shop_id,product_id,sku_id,product_name,sku_label,sale_price,quantity,line_amount) VALUES(1,96,1,1,1,1,'a','b',9000000000000000,100000,5)"), 3819)
    with connect("payment") as db:
        rejects(lambda: q(db, "INSERT INTO payment(id,order_id,user_id,channel,amount,status) VALUES(1,96,1,'EXTERNAL',0,10)"), 3819)
        db.begin()
        try:
            q(db, "INSERT INTO payment(id,order_id,user_id,channel,amount,status) VALUES(1,96,1,'INTERNAL',0,20)")
            q(db, "INSERT INTO payment_settlement(order_id,payment_id,captured_amount) VALUES(96,1,0)")
            rejects(lambda: q(db, "INSERT INTO payment_settlement(order_id,payment_id,captured_amount) VALUES(96,2,0)"), 1062)
        finally:
            db.rollback()
    with connect("promotion") as db:
        rejects(lambda: q(db, "INSERT INTO flash_sale_session(id,title,starts_at,ends_at,status) VALUES(1,'a','2026-01-01','2025-01-01',1)"), 3819)
        assert q(db, "SELECT CAST('2026-01-01 00:00:00.999' AS DATETIME(3)) < CAST('2026-01-01 00:00:01.000' AS DATETIME(3))") == ((1,),)

def race(domain, op):
    # 1,000 submissions released together, 24 concurrent DB workers (bounded pool).
    gate = threading.Event()
    local = threading.local()
    opened = []
    mutex = threading.Lock()
    def job(i):
        gate.wait()
        if not hasattr(local, "db"):
            local.db = connect(domain)
            with mutex:
                opened.append(local.db)
        return op(local.db, i)
    try:
        with ThreadPoolExecutor(max_workers=24) as pool:
            tasks = [pool.submit(job, i) for i in range(1000)]
            gate.set()
            return sum(x.result(timeout=40) for x in tasks)
    finally:
        for db in opened:
            db.close()

def test_1000_stock_last_unit_and_single_release():
    with connect("stock") as db:
        q(db, "INSERT INTO stock(sku_id,capacity_qty,available_qty,reserved_qty,sold_qty) VALUES(1,1,1,0,0)")
        q(db, "INSERT INTO stock_lock_record(id,order_id,sku_id,quantity,status,expires_at) VALUES(1,96,1,1,0,UTC_TIMESTAMP(3))")
        try:
            assert race("stock", lambda c, _: q(c, "UPDATE stock SET available_qty=available_qty-1,reserved_qty=reserved_qty+1,version=version+1 WHERE sku_id=1 AND available_qty>=1")) == 1
            assert q(db, "SELECT available_qty,reserved_qty FROM stock WHERE sku_id=1") == ((0,1),)
            def release(c, _):
                c.begin()
                try:
                    changed = q(c, "UPDATE stock_lock_record SET status=2 WHERE order_id=96 AND sku_id=1 AND status=0")
                    if changed:
                        assert q(c, "UPDATE stock SET reserved_qty=reserved_qty-1,available_qty=available_qty+1 WHERE sku_id=1 AND reserved_qty>=1") == 1
                        q(c, "INSERT INTO stock_log(id,sku_id,order_id,event_key,delta_qty,status) VALUES(1,1,96,'release',1,3)")
                    c.commit()
                    return changed
                except BaseException:
                    c.rollback()
                    raise
            assert race("stock", release) == 1
            assert q(db, "SELECT available_qty,reserved_qty FROM stock WHERE sku_id=1") == ((1,0),)
            assert q(db, "SELECT COUNT(*) FROM stock_log WHERE order_id=96") == ((1,),)
        finally:
            q(db, "DELETE FROM stock_log WHERE id=1")
            q(db, "DELETE FROM stock_lock_record WHERE id=1")
            q(db, "DELETE FROM stock WHERE sku_id=1")


def test_1000_only_one_order_claim_and_close_or_pay():
    with connect("order") as db:
        def create(c, _):
            c.begin()
            try:
                q(c, "INSERT INTO request_idempotency(id,user_id,operation,request_key,request_hash,nonce_hash,expires_at,status,result_id) VALUES(1,1,'submit',UNHEX(SHA2('key',256)),UNHEX(SHA2('body',256)),UNHEX(SHA2('nonce',256)),UTC_TIMESTAMP(3)+INTERVAL 1 HOUR,1,96)")
                q(c, "INSERT INTO order_locator(order_id,user_id,shop_id,shard_no,status) VALUES(96,1,1,0,10)")
                q(c, "INSERT INTO order_00(id,user_id,shop_id,status,goods_amount,shipping_amount,discount_amount,payable_amount,expires_at) VALUES(96,1,1,10,100,0,0,100,UTC_TIMESTAMP(3))")
                c.commit()
                return 1
            except pymysql.IntegrityError as e:
                c.rollback()
                if e.args[0] == 1062:
                    return 0
                raise
            except BaseException:
                c.rollback()
                raise
        def transition(c, i):
            c.begin()
            try:
                target = (20, 60)[i % 2]
                changed = q(c, "UPDATE order_00 SET status=%s,version=version+1 WHERE id=96 AND status=10", (target,))
                if changed:
                    assert q(c, "UPDATE order_locator SET status=%s WHERE order_id=96 AND status=10", (target,)) == 1
                c.commit()
                return changed
            except BaseException:
                c.rollback()
                raise
        try:
            assert race("order", create) == 1
            assert q(db, "SELECT COUNT(*) FROM order_00 WHERE user_id=1 AND id=96") == ((1,),)
            assert q(db, "SELECT COUNT(*) FROM order_00 WHERE user_id=2 AND id=96") == ((0,),)
            assert race("order", transition) == 1
            result = q(db, "SELECT status FROM order_00 WHERE id=96")
            assert result in (((20,),), ((60,),))
            assert q(db, "SELECT status FROM order_locator WHERE order_id=96") == result
        finally:
            q(db, "DELETE FROM order_locator WHERE order_id=96")
            q(db, "DELETE FROM order_00 WHERE id=96")
            q(db, "DELETE FROM request_idempotency WHERE id=1")

def test_1000_coupon_single_claim_lock_release():
    with connect("promotion") as db:
        q(db, "INSERT INTO coupon_template(id,title,threshold_amount,discount_amount,total_qty,claimed_qty,starts_at,ends_at,status) VALUES(1,'a',100,10,1,0,UTC_TIMESTAMP(3),UTC_TIMESTAMP(3)+INTERVAL 1 DAY,1)")
        def claim(c, i):
            c.begin()
            try:
                changed = q(c, "UPDATE coupon_template SET claimed_qty=claimed_qty+1 WHERE id=1 AND claimed_qty<total_qty")
                if changed:
                    q(c, "INSERT INTO user_coupon(id,user_id,template_id,expires_at,status) VALUES(1,%s,1,UTC_TIMESTAMP(3)+INTERVAL 1 DAY,0)", (i+1,))
                c.commit()
                return changed
            except BaseException:
                c.rollback()
                raise
        def transition(c, terminal):
            c.begin()
            try:
                if terminal:
                    change = q(c, "UPDATE user_coupon SET status=0,order_id=NULL WHERE id=1 AND order_id=96 AND status=1")
                else:
                    change = q(c, "UPDATE user_coupon SET status=1,order_id=96 WHERE id=1 AND status=0")
                if change:
                    q(c, "INSERT INTO coupon_operation_log(id,user_id,order_id,coupon_id,status,event_key) VALUES(%s,%s,96,1,%s,%s)",
                      (2 if terminal else 1, owner, 3 if terminal else 1, "release" if terminal else "lock"))
                c.commit()
                return change
            except BaseException:
                c.rollback()
                raise
        try:
            assert race("promotion", claim) == 1
            assert q(db, "SELECT claimed_qty FROM coupon_template WHERE id=1") == ((1,),)
            owner = q(db, "SELECT user_id FROM user_coupon WHERE id=1")[0][0]
            assert race("promotion", lambda c, _: transition(c, False)) == 1
            assert race("promotion", lambda c, _: transition(c, True)) == 1
            assert q(db, "SELECT status,order_id FROM user_coupon WHERE id=1") == ((0,None),)
            assert q(db, "SELECT COUNT(*) FROM coupon_operation_log WHERE coupon_id=1") == ((2,),)
        finally:
            q(db, "DELETE FROM coupon_operation_log WHERE coupon_id=1")
            q(db, "DELETE FROM user_coupon WHERE id=1")
            q(db, "DELETE FROM coupon_template WHERE id=1")

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--drop-empty-ai", action="store_true")
    opt = p.parse_args()
    if opt.drop_empty_ai:
        with connect(role="admin") as admin:
            name = PREFIX + "_ai"
            existing = q(admin, "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=%s", (name,))
            if existing != ((0,),):
                raise SystemExit("Scratch schema not empty; will not drop it.")
            q(admin, f"DROP DATABASE {name}")
        print(f"PASS removed empty {name}; next migration exercises JDBC creation")
    else:
        for test in (test_history_and_accounts, test_seed_and_scoped_sql, test_constraints_and_shards,
                     test_1000_stock_last_unit_and_single_release, test_1000_only_one_order_claim_and_close_or_pay,
                     test_1000_coupon_single_claim_lock_release):
            test()
            print(f"PASS {MODE} {test.__name__}", flush=True)
