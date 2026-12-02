#!/usr/bin/env bash
set -Eeuo pipefail
cd "$(dirname "$0")/.."
image="$(bash scripts/mysql-ci-image.sh)"
umask 077
tmp="$(mktemp -d)"
container=''
cleanup() {
  [[ -z "$container" ]] || docker rm -f "$container" >/dev/null
  rm -f -- "$tmp/env" "$tmp/repeat.log"
  rmdir -- "$tmp"
}
trap cleanup EXIT
python scripts/db_env.py --out "$tmp/env"
set -a; source "$tmp/env"; set +a
container="$(docker run -d --rm -e MYSQL_ROOT_PASSWORD -e MYSQL_ROOT_HOST=% \
  -p 127.0.0.1::3306 "$image" --default-time-zone=+00:00 --max-connections=150)"
export DEVMALL_DB_PORT="$(docker port "$container" 3306/tcp | awk -F: 'NR==1{print $NF}')"
export DEVMALL_DB_ACCOUNT_HOST=%
export DEVMALL_DB_SSL_MODE=DISABLED
db() {
  DEVMALL_DB_ACTION="$1" mvn -B -q -f deploy/db/runner/pom.xml compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java
}
for i in $(seq 1 60); do
  if docker exec "$container" mysqladmin --protocol=tcp ping -h 127.0.0.1 --silent >/dev/null 2>&1; then break; fi
  sleep 2
done
docker exec -i "$container" bash -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot' < deploy/db/00-create.sql
for mode in dev prod; do
  export DEVMALL_DB_MODE="$mode" DEVMALL_DB_PREFIX=stage2d
  if [[ "$mode" == prod ]]; then DEVMALL_DB_PREFIX=stage2p; fi
  db bootstrap
  # Drop only the just-created empty scratch schema to exercise JDBC auto-create.
  python scripts/db_integration.py --drop-empty-ai
  db migrate
  db grant
  db migrate | tee "$tmp/repeat.log"
  test "$(grep -c "^MIGRATE $mode .* applied=0" "$tmp/repeat.log")" -eq 10
  db validate
  python scripts/db_integration.py
done
