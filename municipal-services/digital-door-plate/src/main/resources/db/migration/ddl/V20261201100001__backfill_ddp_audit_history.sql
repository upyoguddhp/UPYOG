-- Copies already recorded DDP events from the garbage tables into the audit trail the dashboards read.
-- Same statements as garbage-service V20270101000008; events already copied are skipped.
-- The garbage tables belong to garbage-service: where they are missing there is nothing to copy, so skip
-- instead of failing, which would stop digital-door-plate from starting.
DO $backfill$
BEGIN
IF to_regclass('public.eg_grbg_account') IS NULL
   OR to_regclass('public.eg_grbg_ddp_action_history') IS NULL
   OR to_regclass('public.eg_grbg_ddp_dispatch') IS NULL
   OR (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'public'
         AND table_name = 'eg_grbg_account_ddp' AND column_name IN ('batch_no', 'ddp_dispatch_date')) < 2 THEN
    RAISE NOTICE 'garbage-service DDP tables not found, DDP history backfill skipped';
    RETURN;
END IF;

-- 1. vendor and ULB verifier actions
INSERT INTO public.eg_grbg_account_ddp_audit
    (garbage_account_uuid, garbage_id, tenant_id, action, to_stage, reason, latitude, longitude,
     performed_by, performed_by_role, performed_at, source)
SELECT h.garbage_account_uuid, acc.garbage_id, h.tenant_id, e.action, e.to_stage, e.reason, e.lat, e.lng,
       h.performed_by, h.actor_role, h.performed_time, 'HISTORY'
FROM public.eg_grbg_ddp_action_history h
JOIN public.eg_grbg_account acc ON acc.uuid = h.garbage_account_uuid
CROSS JOIN LATERAL (VALUES
    (1, CASE WHEN h.action_details->>'vendorPrintVerified' = 'REJECTED' THEN
             CASE WHEN h.action_details->>'ddpRejectionAction' = 'REVALIDATE' THEN 'REJECTED_REVALIDATE' ELSE 'REJECTED_REPRINT' END END,
        CASE WHEN h.action_details->>'ddpRejectionAction' = 'REVALIDATE' THEN 'REJECTED_REVALIDATE' ELSE 'REJECTED_REPRINT' END,
        h.action_details->>'ddpRejectionReason', NULL::text, NULL::text),
    (2, CASE WHEN h.action_details->>'ddpPrintingDone' = 'true' THEN 'PRINTED' END, 'PRINTED', NULL, NULL, NULL),
    (3, CASE WHEN h.action_details->>'vendorPrintVerified' = 'VERIFIED'
             OR (h.action_details->>'vendorPrintVerified' IS NULL AND h.action_details->>'ddpPrintVerified' = 'true')
             THEN 'PRINT_VERIFIED' END, 'PRINT_VERIFIED', NULL, NULL, NULL),
    (4, CASE WHEN h.action_details->>'ddpDispatched' = 'true' THEN 'DISPATCHED' END, 'DISPATCHED', NULL, NULL, NULL),
    (5, CASE WHEN h.action_details->>'ulbVerificationStatus' = 'REJECTED' THEN
             CASE WHEN h.action_details->>'ulbRejectionAction' = 'REVALIDATE' THEN 'ULB_REJECTED_REVALIDATE' ELSE 'ULB_REJECTED_REPRINT' END END,
        CASE WHEN h.action_details->>'ulbRejectionAction' = 'REVALIDATE' THEN 'REJECTED_REVALIDATE' ELSE 'REJECTED_REPRINT' END,
        h.action_details->>'ulbRejectionReason', NULL, NULL),
    (6, CASE WHEN h.action_details->>'ulbVerificationStatus' = 'VERIFIED' THEN 'ULB_VERIFIED' END, 'RECEIVED', NULL, NULL, NULL),
    (7, CASE WHEN h.action_details->>'installationDone' = 'true' THEN 'INSTALLED' END, 'INSTALLED', NULL,
        h.action_details->>'ddpLatitude', h.action_details->>'ddpLongitude')
) AS e(seq, action, to_stage, reason, lat, lng)
WHERE e.action IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM public.eg_grbg_account_ddp_audit a
                  WHERE a.garbage_account_uuid = h.garbage_account_uuid AND a.action = e.action
                    AND a.performed_at = h.performed_time AND a.source IN ('LIVE','HISTORY'))
ORDER BY h.performed_time, e.seq;

-- 2. batch dispatches, which are not written to the action history
INSERT INTO public.eg_grbg_account_ddp_audit
    (garbage_account_uuid, garbage_id, tenant_id, batch_no, action, from_stage, to_stage, performed_by, performed_at, source)
SELECT d.garbage_account_uuid, d.garbage_id, acc.tenant_id, d.batch_no, 'DISPATCHED', 'PRINT_VERIFIED', 'DISPATCHED',
       b.modifiedby, d.ddp_dispatch_date, 'HISTORY'
FROM public.eg_grbg_account_ddp d
JOIN public.eg_grbg_account acc ON acc.uuid = d.garbage_account_uuid
LEFT JOIN public.eg_grbg_ddp_dispatch b ON b.batch_no = d.batch_no
WHERE d.ddp_dispatch_date IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM public.eg_grbg_account_ddp_audit a
                  WHERE a.garbage_account_uuid = d.garbage_account_uuid AND a.action = 'DISPATCHED'
                    AND a.source IN ('LIVE','HISTORY'));

END
$backfill$;
