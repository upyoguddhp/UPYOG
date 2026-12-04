-- One row per hall and day that an approved booking holds. The primary key is what stops two
-- approvals of the same hall and day from both succeeding, even when they arrive at the same moment.
CREATE TABLE IF NOT EXISTS eg_chb_approved_slot_lock (
    tenant_id            character varying(64) NOT NULL,
    community_hall_code  character varying(64) NOT NULL,
    hall_code            character varying(64) NOT NULL,
    booking_date         date NOT NULL,
    booking_no           character varying(64) NOT NULL,
    created_time         bigint NOT NULL,
    CONSTRAINT pk_eg_chb_approved_slot_lock PRIMARY KEY (tenant_id, community_hall_code, hall_code, booking_date)
);

CREATE INDEX IF NOT EXISTS idx_eg_chb_approved_slot_lock_booking_no ON eg_chb_approved_slot_lock (booking_no);

-- Bookings approved before this table existed. Dates are text in either dd-MM-yyyy or yyyy-MM-dd.
-- Days that already clash between two old approvals keep the first one (ON CONFLICT DO NOTHING).
INSERT INTO eg_chb_approved_slot_lock (tenant_id, community_hall_code, hall_code, booking_date, booking_no, created_time)
SELECT b.tenant_id, b.community_hall_code, s.hall_code, d::date, b.booking_no,
       (extract(epoch FROM now()) * 1000)::bigint
FROM eg_chb_booking_detail b
JOIN eg_chb_slot_detail s ON s.booking_id = b.booking_id
CROSS JOIN LATERAL generate_series(
    CASE WHEN s.booking_date ~ '^\d{4}-\d{2}-\d{2}$' THEN to_date(s.booking_date, 'YYYY-MM-DD')
         WHEN s.booking_date ~ '^\d{2}-\d{2}-\d{4}$' THEN to_date(s.booking_date, 'DD-MM-YYYY') END,
    CASE WHEN COALESCE(s.booking_to_date, s.booking_date) ~ '^\d{4}-\d{2}-\d{2}$' THEN to_date(COALESCE(s.booking_to_date, s.booking_date), 'YYYY-MM-DD')
         WHEN COALESCE(s.booking_to_date, s.booking_date) ~ '^\d{2}-\d{2}-\d{4}$' THEN to_date(COALESCE(s.booking_to_date, s.booking_date), 'DD-MM-YYYY')
         -- a placeholder such as default_value means a single day booking
         WHEN s.booking_date ~ '^\d{4}-\d{2}-\d{2}$' THEN to_date(s.booking_date, 'YYYY-MM-DD')
         WHEN s.booking_date ~ '^\d{2}-\d{2}-\d{4}$' THEN to_date(s.booking_date, 'DD-MM-YYYY') END,
    interval '1 day') AS d
WHERE UPPER(b.applicationstatus) = 'APPROVED' AND s.status = 'BOOKED'
ON CONFLICT DO NOTHING;
