#!/usr/bin/env bash
set -Eeuo pipefail

# Only used by disposable CI; never a deployment override.
case "${DEVMALL_DB_TEST_SERIES:-8.0}" in
  8.0) printf '%s\n' 'mysql:8.0.45' ;;
  8.4) printf '%s\n' 'mysql:8.4.13.1@sha256:8c233bad33d520a7aae1c1e619c3a9775f4a1ba2d463d692fada04ec7f40be00' ;;
  *) echo 'Unsupported disposable MySQL series' >&2; exit 2 ;;
esac
