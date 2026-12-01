-- Installation of a plate on the citizen's property, recorded by ULB officials
ALTER TABLE public.eg_grbg_account_ddp ADD COLUMN IF NOT EXISTS installation_status VARCHAR(16);
ALTER TABLE public.eg_grbg_account_ddp ADD COLUMN IF NOT EXISTS installation_date BIGINT;
ALTER TABLE public.eg_grbg_account_ddp ADD COLUMN IF NOT EXISTS installation_rejection_reason VARCHAR(500);
ALTER TABLE public.eg_grbg_account_ddp ADD COLUMN IF NOT EXISTS installation_rejection_action VARCHAR(16);
