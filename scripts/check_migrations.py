"""Database design lint and immutable-base check (stdlib)."""
import argparse
from pathlib import Path
import re
import subprocess
import sys

VERSION = re.compile(r"V([1-9][0-9]*)__[a-z0-9_]+\.sql")
ROOT = Path(__file__).resolve().parents[1]
DOMAINS = (ROOT / "deploy/db/domains.txt").read_text().split()
BASE = "src/main/resources/db"

def stable_path(p):
    return re.fullmatch(r"server/devmall-[a-z]+-service/src/main/resources/db/(migration|seed/dev)/V[^/]+\.sql", p)

def test_migration_layout():
    assert len(DOMAINS) == len(set(DOMAINS)) == 10
    found = set()
    for d in DOMAINS:
        res = ROOT / "server" / f"devmall-{d}-service" / BASE
        core = list((res/"migration").glob("*.sql"))
        dev = list((res/"seed/dev").glob("*.sql"))
        assert res/"migration/V1__init_schema.sql" in core
        assert res/"seed/dev/V2__init_data.sql" in dev
        assert "V2__init_data.sql" not in {p.name for p in core}
        matches = [VERSION.fullmatch(p.name) for p in core+dev]
        assert all(matches), d
        versions = sorted(int(m[1]) for m in matches)
        assert versions == list(range(1, len(versions)+1)), d
        found.update(p.relative_to(ROOT).as_posix() for p in core+dev)
    all_sql = {p.relative_to(ROOT).as_posix() for p in (ROOT/"server").rglob("*.sql")}
    assert all_sql == found, "Unscanned migration file"

def test_schema_structure():
    build = (ROOT/"deploy/db/00-create.sql").read_text(encoding="utf-8")
    assert set(re.findall(r"CREATE DATABASE IF NOT EXISTS devmall_([a-z]+)\b", build)) == set(DOMAINS)
    keys = set()
    for path in (ROOT/"server").rglob("V1__init_schema.sql"):
        sql = path.read_text(encoding="utf-8")
        assert not re.search(r"\b(?:FOREIGN KEY|REFERENCES|AUTO_INCREMENT)\b", sql.replace("AUTO_INCREMENT|", "").replace("AUTO_INCREMENT COMMENT '内部流水'", ""), re.I), path
        assert "DEFAULT CHARSET=utf8mb4" in sql
        assert not re.search(r"\b(?:INSERT INTO|DELETE FROM|DROP TABLE)\b", sql), path
        for table, body in re.findall(r"CREATE TABLE IF NOT EXISTS .([a-z_0-9]+). \(\n(.*?)\n\) ENGINE=InnoDB", sql, re.S):
            assert "create_time DATETIME(3)" in body and "update_time DATETIME(3)" in body, table
            assert "PRIMARY KEY" in body and "COMMENT" in body, table
            keys.add(table)
    assert {"user", "role", "permission", "product", "stock", "cart_item", "order_00", "payment",
            "flash_sale_product", "chat_member", "ai_feedback", "undo_log"}.issubset(keys)
    for path in (ROOT/"server").rglob("V2__init_data.sql"):
        assert "START TRANSACTION;" in path.read_text(encoding="utf-8") and "COMMIT;" in path.read_text(encoding="utf-8")

def test_immutable_migrations(base):
    data = subprocess.check_output(
        ["git", "diff", "--no-renames", "--name-status", "-z", base, "HEAD", "--", "server"], cwd=ROOT
    ).decode("utf-8").split("\0")
    pairs = list(zip(data[0::2], data[1::2]))
    bad = [name for status, name in pairs if status != "A" and stable_path(name)]
    if bad:
        raise AssertionError("Existing migrations changed: " + ", ".join(bad))

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--base")
    args = p.parse_args()
    scr = (test_migration_layout, test_schema_structure)
    try:
        for test in scr:
            test()
            print("PASS", test.__name__)
        if args.base:
            test_immutable_migrations(args.base)
            print("PASS test_immutable_migrations")
    except (AssertionError, subprocess.CalledProcessError) as e:
        sys.exit(str(e) or "Database structure check failed")
