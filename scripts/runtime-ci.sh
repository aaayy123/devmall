#!/usr/bin/env bash
set -Eeuo pipefail
cd "$(dirname "$0")/.."
# GitHub Actions service containers only; never use this on an existing database.
: "${DEVMALL_IT_MYSQL_PORT:?CI MySQL port missing}" "${DEVMALL_IT_REDIS_PORT:?CI Redis port missing}"
tmp="$(mktemp -d)"
app=''
cleanup() {
  if [[ -n "$app" ]]; then kill "$app" 2>/dev/null || true; wait "$app" || true; fi
  rm -f -- "$tmp/env" "$tmp/api.log"
  rmdir -- "$tmp"
}
trap cleanup EXIT
umask 077
python scripts/db_env.py --out "$tmp/env" --port "$DEVMALL_IT_MYSQL_PORT"
set -a; source "$tmp/env"; set +a
export DEVMALL_DB_ACCOUNT_HOST=% DEVMALL_REDIS_PORT="$DEVMALL_IT_REDIS_PORT"
export DEVMALL_HTTP_PORT=18080 DEVMALL_DB_ACTION=all DEVMALL_COMMERCE_MODE=legacy
python - <<'PY'
# CI initializes its own admin password before using the migrator.
import os
import pymysql
with pymysql.connect(host="127.0.0.1",port=int(os.environ["DEVMALL_DB_PORT"]),user="root",autocommit=True) as conn:
    with conn.cursor() as cur:
        cur.execute("SELECT CURRENT_USER()")
        if cur.fetchone()[0] != "root@%":
            raise RuntimeError("Unexpected CI admin account")
        cur.execute("ALTER USER 'root'@'%%' IDENTIFIED BY %s", (os.environ["MYSQL_ROOT_PASSWORD"],))
PY
mvn -B -q -f deploy/db/runner/pom.xml compile exec:java
unset MYSQL_ROOT_PASSWORD DEVMALL_DB_ACTION
java -jar server/mall-service/target/mall-service-0.5.0-SNAPSHOT.jar >"$tmp/api.log" 2>&1 &
app=$!
for i in $(seq 1 50); do
  if curl -fsS 'http://127.0.0.1:18080/api/v1/health' >/dev/null; then break; fi
  if ! kill -0 "$app" 2>/dev/null; then tail -n 30 "$tmp/api.log"; exit 1; fi
  sleep 1
done
DEVMALL_SMOKE_ALLOW_WRITES=1 python scripts/runtime_smoke.py
DEVMALL_SMOKE_ALLOW_WRITES=1 python scripts/runtime_race.py
