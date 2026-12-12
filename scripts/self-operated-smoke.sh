#!/usr/bin/env bash
set -Eeuo pipefail
cd "$(dirname "$0")/.."

if [[ "${DEVMALL_DB_PREFIX:-}" != refdev || "${DEVMALL_DB_MODE:-}" != dev ||
      "${DEVMALL_DB_HOST:-}" != 127.0.0.1 || "${DEVMALL_COMMERCE_MODE:-}" != single ||
      "${DEVMALL_REFINEMENT_ALLOW_WRITES:-}" != 1 ]]; then
  echo 'Use the disposable loopback refdev single-store DEV fixture; opt into writes.' >&2
  exit 2
fi
: "${DEVMALL_DB_PORT:?Fixture MySQL port missing}" "${DEVMALL_REFINEMENT_BASE:?Fixture API URL missing}"
python scripts/verify_contact_accounts.py
python scripts/verify_self_operated.py
python scripts/verify_order_recovery.py
python scripts/verify_operations_catalog_page.py
python scripts/verify_catalog_drafts.py
python scripts/verify_catalog_edit.py
python scripts/verify_stock_restock.py
python scripts/verify_cart_reorder.py
python scripts/verify_order_picking.py
python scripts/verify_customer_paths.py
python scripts/verify_store_guides.py
python scripts/verify_assistant_stock.py
