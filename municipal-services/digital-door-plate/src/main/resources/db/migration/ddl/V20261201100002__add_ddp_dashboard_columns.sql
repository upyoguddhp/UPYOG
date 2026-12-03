-- Newer garbage table columns the dashboards read, for databases where garbage-service has not added them yet.
-- Same changes as garbage-service V20261210090000, V20261213090000, V20270101000001 and V20270101000007.
-- All four use IF NOT EXISTS, so they still run cleanly after this. Do not add columns here whose
-- garbage-service migration has no IF NOT EXISTS: that migration would then fail.
ALTER TABLE IF EXISTS public.eg_grbg_account_ddp
    ADD COLUMN IF NOT EXISTS ddp_print_verified boolean DEFAULT false,
    ADD COLUMN IF NOT EXISTS batch_no VARCHAR(64),
    ADD COLUMN IF NOT EXISTS ddp_dispatched boolean DEFAULT false,
    ADD COLUMN IF NOT EXISTS ddp_dispatch_date int8,
    ADD COLUMN IF NOT EXISTS ulb_verification_status VARCHAR(20),
    ADD COLUMN IF NOT EXISTS ulb_rejection_reason VARCHAR(1000),
    ADD COLUMN IF NOT EXISTS ulb_rejection_action VARCHAR(20);

ALTER TABLE IF EXISTS public.eg_grbg_ddp_dispatch
    ADD COLUMN IF NOT EXISTS received_count INTEGER,
    ADD COLUMN IF NOT EXISTS receiving_remarks VARCHAR(1000);
