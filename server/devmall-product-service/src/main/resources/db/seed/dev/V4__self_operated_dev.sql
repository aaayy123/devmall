-- DEV only. Point to an existing store with active stock; do not reassign historical products.
INSERT INTO storefront_config(slot,shop_id) VALUES(1,820000000000000002) ON DUPLICATE KEY UPDATE slot=slot;
