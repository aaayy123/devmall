"""Generate private, unique DEV credentials; does not overwrite files."""
import argparse
import re
import secrets
from pathlib import Path

root = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser()
p.add_argument("--out", type=Path, default=root/".env")
p.add_argument("--port", type=int, default=3307)
p.add_argument("--prefix", default="devmall")
p.add_argument("--redis-port", type=int, default=6379)
p.add_argument("--native", action="store_true", help="Use an existing MySQL instance; do not generate an administrator password")
a = p.parse_args()
if not all(1 <= port <= 65535 for port in (a.port, a.redis_port)):
    p.error("Port out of range")
if not re.fullmatch(r"[a-z][a-z0-9]{1,7}", a.prefix):
    p.error("Invalid database prefix")
domains = (root/"deploy/db/domains.txt").read_text().split()
entries = {} if a.native else {"MYSQL_ROOT_PASSWORD": secrets.token_hex(32)}
entries.update({"DEVMALL_DB_HOST": "127.0.0.1", "DEVMALL_DB_PORT": str(a.port),
           "DEVMALL_DB_PREFIX": a.prefix, "DEVMALL_DB_SSL_MODE": "DISABLED", "DEVMALL_DB_MODE": "dev",
           "DEVMALL_REDIS_PORT": str(a.redis_port),
           "DEVMALL_JWT_KEY": secrets.token_hex(32), "DEVMALL_DATA_KEY": secrets.token_hex(32),
           "DEVMALL_COOKIE_SECURE": "false", "DEVMALL_DEMO_PAYMENT": "true"})
for d in domains:
    for r in ("APP", "MIGRATOR"):
        entries[f"DEVMALL_{d.upper()}_{r}_PASSWORD"] = secrets.token_hex(32)
with a.out.open("x", encoding="utf-8") as env:
    a.out.chmod(0o600)
    env.writelines(f"{k}={v}\n" for k, v in entries.items())
print("Generated private local DEV configuration")
