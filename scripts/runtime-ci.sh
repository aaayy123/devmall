#!/usr/bin/env bash
set -Eeuo pipefail
cd "$(dirname "$0")/.."
# GitHub Actions service containers only; never use this on an existing database.
[[ "${GITHUB_ACTIONS:-}" == true ]] || { echo 'Use a GitHub Actions service container.' >&2; exit 2; }
: "${DEVMALL_IT_MYSQL_PORT:?CI MySQL port missing}" "${DEVMALL_IT_REDIS_PORT:?CI Redis port missing}"
mode="${DEVMALL_IT_COMMERCE_MODE:-legacy}"
case "$mode" in
  legacy) prefix=devmall; port=18080 ;;
  single) prefix=refdev; port=18082 ;;
  *) echo 'Unsupported DEV commerce mode.' >&2; exit 2 ;;
esac

umask 077
tmp="$(mktemp -d)"
app=''
cleanup() {
  status=$?
  if [[ "$status" -ne 0 && -r "$tmp/api.log" ]]; then tail -n 40 "$tmp/api.log" >&2; fi
  if [[ -n "$app" ]]; then kill "$app" 2>/dev/null || true; wait "$app" || true; fi
  rm -f -- "$tmp/env" "$tmp/api.log"
  rmdir -- "$tmp"
}
trap cleanup EXIT
python scripts/db_env.py --out "$tmp/env" --port "$DEVMALL_IT_MYSQL_PORT" --prefix "$prefix"
set -a; source "$tmp/env"; set +a
export DEVMALL_DB_ACCOUNT_HOST=% DEVMALL_REDIS_PORT="$DEVMALL_IT_REDIS_PORT"
export DEVMALL_HTTP_PORT="$port" DEVMALL_DB_ACTION=all DEVMALL_COMMERCE_MODE="$mode"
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
mvn -B -q -f deploy/db/runner/pom.xml compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java
unset MYSQL_ROOT_PASSWORD DEVMALL_DB_ACTION
# The fixture needs its app credentials for DB assertions, not the migration users.
for key in ${!DEVMALL_@}; do
  if [[ "$key" == *_MIGRATOR_PASSWORD ]]; then unset "$key"; fi
done
java -jar server/mall-service/target/mall-service-0.5.0-SNAPSHOT.jar >"$tmp/api.log" 2>&1 &
app=$!
base="http://127.0.0.1:$port"
ready=0
for ((i=0;i<50;i++)); do
  if curl -fsS --max-time 2 "$base/api/v1/health" >/dev/null 2>&1; then ready=1; break; fi
  if ! kill -0 "$app" 2>/dev/null; then break; fi
  sleep 1
done
if [[ "$ready" != 1 ]]; then echo "API for $mode is not ready." >&2; exit 1; fi

if [[ "$mode" == single ]]; then
  DEVMALL_REFINEMENT_BASE="$base" DEVMALL_REFINEMENT_ALLOW_WRITES=1 bash scripts/self-operated-smoke.sh
else
  DEVMALL_TEST_BASE="$base" DEVMALL_SMOKE_ALLOW_WRITES=1 python scripts/runtime_smoke.py
  DEVMALL_TEST_BASE="$base" DEVMALL_SMOKE_ALLOW_WRITES=1 python scripts/runtime_race.py
fi
