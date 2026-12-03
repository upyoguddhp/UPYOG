package org.egov.digitaldoorplate.repository;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/**
 * Read-only queries behind the DDP dashboards. Every query runs over a
 * {@code plates} CTE that carries one derived lifecycle stage per plate
 * (see {@link #STAGE_SQL}), so the funnel always adds up.
 */
@Repository
public class DdpDashboardRepository {

	/** Single lifecycle stage per eg_grbg_account_ddp row aliased {@code d}. Keep in step with DdpAuditRepository. */
	static final String STAGE_SQL = "CASE "
			+ "WHEN COALESCE(d.installation_done,false) THEN 'INSTALLED' "
			// a ULB rejection also sets ulb_verified, so it has to be tested before RECEIVED
			+ "WHEN UPPER(COALESCE(d.ulb_verification_status,'')) = 'REJECTED' THEN "
			+ "CASE WHEN d.ulb_rejection_action = 'REVALIDATE' THEN 'REJECTED_REVALIDATE' ELSE 'REJECTED_REPRINT' END "
			+ "WHEN COALESCE(d.ulb_verified,false) THEN 'RECEIVED' "
			+ "WHEN COALESCE(d.ddp_dispatched,false) THEN 'DISPATCHED' "
			// vendor_print_verified stays REJECTED (and ddp_print_verified true) until the vendor verifies again
			+ "WHEN UPPER(COALESCE(d.vendor_print_verified,'')) = 'REJECTED' THEN CASE "
			+ "WHEN COALESCE(d.ddp_printing_done,false) THEN 'PRINTED' "
			+ "WHEN d.ddp_rejection_action = 'REVALIDATE' THEN "
			+ "CASE WHEN COALESCE(d.is_ready_for_printing,false) THEN 'READY' ELSE 'REJECTED_REVALIDATE' END "
			+ "ELSE 'REJECTED_REPRINT' END "
			+ "WHEN COALESCE(d.ddp_print_verified,false) THEN 'PRINT_VERIFIED' "
			+ "WHEN COALESCE(d.ddp_printing_done,false) THEN 'PRINTED' "
			+ "WHEN COALESCE(d.is_ready_for_printing,false) THEN 'READY' "
			+ "ELSE 'NOT_READY' END";

	/** audit actions only a print vendor performs. */
	private static final String VENDOR_ACTIONS = "('PRINTED','PRINT_VERIFIED','REJECTED_REPRINT','REJECTED_REVALIDATE','DISPATCHED')";

	/** MIGRATED rows are placeholders (their time may be the migration time), so they never count as real events. */
	private static final String REAL_EVENTS = "source IN ('LIVE','HISTORY')";

	private static final String ULB_REJECTED = "UPPER(COALESCE(d.ulb_verification_status,'')) = 'REJECTED'";

	private static final String PLATES_CTE = "WITH plates AS (SELECT d.garbage_account_uuid AS uuid, d.garbage_id, "
			+ "acc.tenant_id, ad.ward_name AS ward, d.batch_no, d.ddp_latitude AS lat, d.ddp_longitude AS lng, "
			+ "d.ddp_dispatch_date AS dispatched_at, "
			+ "CASE WHEN " + ULB_REJECTED + " THEN d.ulb_rejection_reason ELSE d.ddp_rejection_reason END AS reason, "
			+ "CASE WHEN " + ULB_REJECTED + " THEN 'ULB' ELSE 'VENDOR' END AS rejected_by, "
			+ "(SELECT app.application_no FROM eg_grbg_application app WHERE app.garbage_id = acc.garbage_id LIMIT 1) AS app_no, "
			+ STAGE_SQL + " AS stage, "
			// milestones for the ULB report. ddp_print_verified and ulb_verified are also set by rejections.
			+ "(UPPER(COALESCE(d.vendor_print_verified,'')) <> 'REJECTED' AND (COALESCE(d.ddp_print_verified,false) "
			+ "OR UPPER(COALESCE(d.vendor_print_verified,'')) = 'VERIFIED')) AS vendor_verified, "
			+ "COALESCE(d.ddp_dispatched,false) AS dispatched, "
			+ "COALESCE(d.is_ready_for_printing,false) AS ready, "
			+ "COALESCE(d.ddp_printing_done,false) AS printing_done, "
			+ "(UPPER(COALESCE(d.vendor_print_verified,'')) = 'REJECTED') AS vendor_rejected, "
			+ "EXISTS (SELECT 1 FROM eg_grbg_ddp_dispatch rb WHERE rb.batch_no = d.batch_no AND rb.status = 'RECEIVED') AS batch_received, "
			+ "COALESCE(d.ulb_verified,false) AS ulb_acted, "
			+ "(" + ULB_REJECTED + " AND NOT COALESCE(d.installation_done,false)) AS ulb_rejected, "
			// GREATEST skips nulls; the result stays null when no real timestamp exists
			+ "GREATEST((SELECT MAX(a.performed_at) FROM eg_grbg_account_ddp_audit a "
			+ "WHERE a.garbage_account_uuid = d.garbage_account_uuid AND a." + REAL_EVENTS + "), "
			+ "(SELECT MAX(h.performed_time) FROM eg_grbg_ddp_action_history h "
			+ "WHERE h.garbage_account_uuid = d.garbage_account_uuid), "
			+ "d.ddp_dispatch_date, d.ready_for_printing_date) AS stage_at "
			+ "FROM eg_grbg_account_ddp d JOIN eg_grbg_account acc ON acc.uuid = d.garbage_account_uuid "
			+ "LEFT JOIN LATERAL (SELECT a.ward_name FROM eg_grbg_address a WHERE a.garbage_id = acc.garbage_id "
			+ "ORDER BY a.is_active DESC NULLS LAST LIMIT 1) ad ON true WHERE COALESCE(acc.is_active,true) %s) ";

	@Autowired
	private NamedParameterJdbcTemplate jdbc;

	/** Optional filters; every plate based figure is narrowed by all of them. */
	@lombok.Value
	@lombok.Builder(toBuilder = true)
	public static class Scope {
		String tenantId;
		String ward;
		String batchNo;
		/** uuid of the vendor user who acted on the plate */
		String vendor;
	}

	private static String vendorExists(String plateAlias) {
		return "EXISTS (SELECT 1 FROM eg_grbg_account_ddp_audit v WHERE v.garbage_account_uuid = " + plateAlias
				+ ".garbage_account_uuid AND v.performed_by = :vendor AND v.action IN " + VENDOR_ACTIONS + ")";
	}

	private String plates(Scope scope, Map<String, Object> params) {
		StringBuilder filter = new StringBuilder();
		if (StringUtils.hasText(scope.getTenantId())) {
			filter.append(" AND acc.tenant_id = :tenantId");
			params.put("tenantId", scope.getTenantId());
		}
		if (StringUtils.hasText(scope.getWard())) {
			filter.append(" AND ad.ward_name = :ward");
			params.put("ward", scope.getWard());
		}
		if (StringUtils.hasText(scope.getBatchNo())) {
			filter.append(" AND d.batch_no = :batchNo");
			params.put("batchNo", scope.getBatchNo());
		}
		if (StringUtils.hasText(scope.getVendor())) {
			filter.append(" AND ").append(vendorExists("d"));
			params.put("vendor", scope.getVendor());
		}
		return String.format(PLATES_CTE, filter);
	}

	private Map<String, Object> base(long now) {
		Map<String, Object> params = new HashMap<>();
		params.put("now", now);
		return params;
	}

	public Map<String, String> getConfig() {
		Map<String, String> out = new LinkedHashMap<>();
		for (Map<String, Object> row : jdbc.queryForList(
				"SELECT config_key, config_value FROM eg_grbg_ddp_dashboard_config", new HashMap<String, Object>())) {
			out.put(String.valueOf(row.get("config_key")), String.valueOf(row.get("config_value")));
		}
		return out;
	}

	public List<Map<String, Object>> getSla() {
		return jdbc.queryForList("SELECT stage, label, sla_hours AS \"slaHours\" FROM eg_grbg_ddp_stage_sla ORDER BY sort_order",
				new HashMap<>());
	}

	/** count + overdue per derived stage. */
	public List<Map<String, Object>> stageCounts(Scope scope, long now) {
		Map<String, Object> p = base(now);
		return jdbc.queryForList(plates(scope, p)
				+ "SELECT pl.stage, COUNT(*) AS count, "
				+ "COUNT(*) FILTER (WHERE s.sla_hours IS NOT NULL AND pl.stage_at IS NOT NULL "
				+ "AND :now - pl.stage_at > s.sla_hours * 3600000::bigint) AS overdue "
				+ "FROM plates pl LEFT JOIN eg_grbg_ddp_stage_sla s ON s.stage = pl.stage "
				+ "WHERE pl.stage <> 'NOT_READY' GROUP BY pl.stage", p);
	}

	/**
	 * Plates that have completed each lifecycle step, keyed by stage card: a plate stays counted after it moves on.
	 * REJECTED is the exception: it counts plates still marked rejected by the vendor or the ULB.
	 */
	public Map<String, Object> milestones(Scope scope, long now) {
		Map<String, Object> p = base(now);
		return jdbc.queryForMap(plates(scope, p)
				+ "SELECT COUNT(*) FILTER (WHERE ready) AS \"READY\", "
				// a plate that was print verified or dispatched has necessarily been printed
				+ "COUNT(*) FILTER (WHERE printing_done OR vendor_verified OR dispatched) AS \"PRINTED\", "
				+ "COUNT(*) FILTER (WHERE vendor_verified) AS \"PRINT_VERIFIED\", "
				+ "COUNT(*) FILTER (WHERE (vendor_rejected AND stage <> 'INSTALLED') OR ulb_rejected) AS \"REJECTED\", "
				+ "COUNT(*) FILTER (WHERE dispatched) AS \"DISPATCHED\", "
				+ "COUNT(*) FILTER (WHERE stage = 'INSTALLED' OR (ulb_acted AND NOT ulb_rejected)) AS \"RECEIVED\", "
				+ "COUNT(*) FILTER (WHERE stage = 'INSTALLED') AS \"INSTALLED\" "
				+ "FROM plates WHERE stage <> 'NOT_READY'", p);
	}

	/** whole days spent in READY with plate counts; days is null when no timestamp was ever recorded. */
	public List<Map<String, Object>> readyAgeDays(Scope scope, long now) {
		Map<String, Object> p = base(now);
		return jdbc.queryForList(plates(scope, p)
				+ "SELECT FLOOR((:now - stage_at) / 86400000.0)::int AS days, COUNT(*) AS count "
				+ "FROM plates WHERE stage = 'READY' GROUP BY 1", p);
	}

	public List<Map<String, Object>> rejections(Scope scope, int limit, long now) {
		Map<String, Object> p = base(now);
		p.put("limit", limit);
		return jdbc.queryForList(plates(scope, p)
				+ "SELECT uuid AS id, garbage_id AS \"garbageId\", app_no AS \"applicationNo\", tenant_id AS \"tenantId\", ward, reason, "
				+ "rejected_by AS \"rejectedBy\", stage, stage_at AS \"since\" FROM plates "
				+ "WHERE stage LIKE 'REJECTED%' ORDER BY stage_at ASC NULLS LAST LIMIT :limit", p);
	}

	public List<Map<String, Object>> wardProgress(Scope scope, int limit, long now) {
		Map<String, Object> p = base(now);
		p.put("limit", limit);
		return jdbc.queryForList(plates(scope, p)
				+ "SELECT COALESCE(ward,'Unassigned') AS ward, COUNT(*) AS total, "
				+ "COUNT(*) FILTER (WHERE stage = 'INSTALLED') AS installed, "
				+ "COUNT(*) FILTER (WHERE stage IN ('RECEIVED','INSTALLED')) AS received "
				+ "FROM plates WHERE stage <> 'NOT_READY' GROUP BY 1 ORDER BY total DESC, 1 LIMIT :limit", p);
	}

	public List<Map<String, Object>> ulbProgress(Scope scope, int limit, long now) {
		Map<String, Object> p = base(now);
		p.put("limit", limit);
		return jdbc.queryForList(plates(scope, p)
				+ "SELECT tenant_id AS \"tenantId\", COUNT(*) AS total, "
				+ "COUNT(*) FILTER (WHERE stage = 'INSTALLED') AS installed FROM plates "
				+ "WHERE stage <> 'NOT_READY' GROUP BY tenant_id ORDER BY total DESC, 1 LIMIT :limit", p);
	}

	/**
	 * Cumulative milestone counts per ULB: a plate stays counted after it moves on, unlike the stage cards.
	 * A plate is received once its batch is received, or once the ULB has acted on or installed it.
	 */
	public List<Map<String, Object>> ulbReport(Scope scope, long now) {
		Map<String, Object> p = base(now);
		return jdbc.queryForList(plates(scope, p)
				+ "SELECT tenant_id AS \"tenantId\", COUNT(*) FILTER (WHERE ready) AS \"readyForPrinting\", "
				+ "COUNT(*) FILTER (WHERE vendor_verified) AS \"vendorVerified\", "
				+ "COUNT(*) FILTER (WHERE dispatched) AS \"dispatched\", "
				+ "COUNT(*) FILTER (WHERE batch_received OR ulb_acted OR stage = 'INSTALLED') AS \"receivedAtUlb\", "
				+ "COUNT(DISTINCT batch_no) FILTER (WHERE batch_received) AS \"batchesReceived\", "
				+ "COUNT(*) FILTER (WHERE stage = 'INSTALLED' OR (ulb_acted AND NOT ulb_rejected)) AS \"verifiedAtUlb\", "
				+ "COUNT(*) FILTER (WHERE ulb_rejected) AS \"rejectedAtUlb\", "
				+ "COUNT(*) FILTER (WHERE stage = 'INSTALLED') AS \"installed\" "
				+ "FROM plates WHERE stage <> 'NOT_READY' GROUP BY tenant_id ORDER BY tenant_id", p);
	}

	/** plates that carry coordinates: installed, still pending, or past their stage SLA. */
	public List<Map<String, Object>> geo(Scope scope, int limit, long now) {
		Map<String, Object> p = base(now);
		p.put("limit", limit);
		return jdbc.queryForList(plates(scope, p)
				+ "SELECT pl.lat, pl.lng, pl.ward, pl.app_no AS \"applicationNo\", CASE "
				+ "WHEN pl.stage = 'INSTALLED' THEN 'INSTALLED' "
				+ "WHEN s.sla_hours IS NOT NULL AND pl.stage_at IS NOT NULL "
				+ "AND :now - pl.stage_at > s.sla_hours * 3600000::bigint THEN 'OVERDUE' ELSE 'PENDING' END AS status "
				+ "FROM plates pl LEFT JOIN eg_grbg_ddp_stage_sla s ON s.stage = pl.stage "
				+ "WHERE pl.stage <> 'NOT_READY' AND NULLIF(TRIM(pl.lat),'') IS NOT NULL "
				+ "AND NULLIF(TRIM(pl.lng),'') IS NOT NULL LIMIT :limit", p);
	}

	/** counts behind the ULB "needs attention" list. */
	public Map<String, Object> attention(Scope scope, long now, int stuckDays) {
		Map<String, Object> p = base(now);
		p.put("stuckMs", stuckDays * 86400000L);
		return jdbc.queryForMap(plates(scope, p)
				+ "SELECT COUNT(*) FILTER (WHERE stage IN ('DISPATCHED','RECEIVED') AND dispatched_at IS NOT NULL "
				+ "AND :now - dispatched_at > :stuckMs) AS \"stuck\", "
				+ "COUNT(*) FILTER (WHERE stage = 'INSTALLED' AND (NULLIF(TRIM(lat),'') IS NULL "
				+ "OR NULLIF(TRIM(lng),'') IS NULL)) AS \"noGeo\", "
				+ "COUNT(*) FILTER (WHERE stage LIKE 'REJECTED%') AS \"rejected\" FROM plates", p);
	}

	/** submitted batches in scope, one row per batch with its plate counts. */
	private String batchSql(Scope scope, Map<String, Object> p) {
		StringBuilder where = new StringBuilder(" WHERE b.status <> 'INITIATED'");
		// the ULB is matched through the plates, because batch.ulb holds a free text ULB name
		if (StringUtils.hasText(scope.getTenantId())) {
			where.append(" AND EXISTS (SELECT 1 FROM eg_grbg_account_ddp x JOIN eg_grbg_account a ON a.uuid = x.garbage_account_uuid "
					+ "WHERE x.batch_no = b.batch_no AND a.tenant_id = :tenantId)");
			p.put("tenantId", scope.getTenantId());
		}
		if (StringUtils.hasText(scope.getWard())) {
			where.append(" AND b.ward = :ward");
			p.put("ward", scope.getWard());
		}
		if (StringUtils.hasText(scope.getBatchNo())) {
			where.append(" AND b.batch_no = :batchNo");
			p.put("batchNo", scope.getBatchNo());
		}
		if (StringUtils.hasText(scope.getVendor())) {
			where.append(" AND EXISTS (SELECT 1 FROM eg_grbg_account_ddp x WHERE x.batch_no = b.batch_no AND ")
					.append(vendorExists("x")).append(")");
			p.put("vendor", scope.getVendor());
		}
		return "SELECT b.batch_no AS \"batchNo\", b.ulb, b.ward, b.status, b.dispatch_date AS \"dispatchDate\", "
				+ "b.ulb_receiving_date AS \"receivedDate\", b.received_by AS \"receivedBy\", "
				+ "b.received_count AS \"receivedCount\", b.receiving_remarks AS \"receivingRemarks\", "
				+ "(SELECT a.tenant_id FROM eg_grbg_account_ddp x JOIN eg_grbg_account a ON a.uuid = x.garbage_account_uuid "
				+ "WHERE x.batch_no = b.batch_no LIMIT 1) AS \"tenantId\", "
				+ "(SELECT COUNT(*) FROM eg_grbg_account_ddp d WHERE d.batch_no = b.batch_no) AS plates, "
				+ "(SELECT COUNT(*) FROM eg_grbg_account_ddp d WHERE d.batch_no = b.batch_no AND (d.installation_done "
				+ "OR (COALESCE(d.ulb_verified,false) AND NOT " + ULB_REJECTED + "))) AS \"verifiedPlates\" "
				+ "FROM eg_grbg_ddp_dispatch b" + where;
	}

	public List<Map<String, Object>> batches(Scope scope, int limit) {
		Map<String, Object> p = new HashMap<>();
		p.put("limit", limit);
		return jdbc.queryForList(batchSql(scope, p) + " ORDER BY b.dispatch_date DESC NULLS LAST LIMIT :limit", p);
	}

	/** batches dispatched before the cut-off that still have unverified plates. */
	public long overdueBatches(Scope scope, long dispatchedBefore) {
		Map<String, Object> p = new HashMap<>();
		p.put("cutoff", dispatchedBefore);
		Long n = jdbc.queryForObject("SELECT COUNT(*) FROM (" + batchSql(scope, p) + ") q "
				+ "WHERE q.\"dispatchDate\" < :cutoff AND q.\"verifiedPlates\" < q.plates", p, Long.class);
		return n == null ? 0 : n;
	}

	/** plates per day and action inside [from,to]. */
	public List<Map<String, Object>> trend(Scope scope, long from, long to, String zone) {
		Map<String, Object> p = new HashMap<>();
		p.put("from", from);
		p.put("to", to);
		p.put("zone", zone);
		return jdbc.queryForList(plates(scope, p)
				+ "SELECT day, action, COUNT(DISTINCT uuid) AS count FROM ("
				+ "SELECT TO_CHAR(TO_TIMESTAMP(a.performed_at / 1000.0) AT TIME ZONE :zone, 'YYYY-MM-DD') AS day, "
				+ "a.action, pl.uuid FROM eg_grbg_account_ddp_audit a JOIN plates pl ON pl.uuid = a.garbage_account_uuid "
				+ "WHERE a." + REAL_EVENTS + " AND a.performed_at BETWEEN :from AND :to) t GROUP BY day, action", p);
	}

	/** every real event of the plates in scope with the previous event of the same plate. */
	private String events(Scope scope, Map<String, Object> p) {
		return plates(scope, p) + ", ev AS (SELECT a.garbage_account_uuid AS uuid, a.action, a.performed_at, a.performed_by, "
				+ "a.performed_by_name, LAG(a.performed_at) OVER w AS prev_at, LAG(a.to_stage) OVER w AS prev_stage "
				+ "FROM eg_grbg_account_ddp_audit a JOIN plates pl ON pl.uuid = a.garbage_account_uuid "
				+ "WHERE a." + REAL_EVENTS + " WINDOW w AS (PARTITION BY a.garbage_account_uuid ORDER BY a.performed_at, a.id)) ";
	}

	/** median hours spent in each stage (time between consecutive audit events). */
	public List<Map<String, Object>> turnaround(Scope scope, long from, long to) {
		Map<String, Object> p = new HashMap<>();
		p.put("from", from);
		p.put("to", to);
		return jdbc.queryForList(events(scope, p)
				+ "SELECT prev_stage AS stage, COUNT(*) AS count, "
				+ "PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY (performed_at - prev_at) / 3600000.0) AS \"medianHours\" "
				+ "FROM ev WHERE prev_at IS NOT NULL AND performed_at BETWEEN :from AND :to GROUP BY prev_stage", p);
	}

	/** average hours from the latest print to dispatch, for plates dispatched inside [from,to]. */
	public Map<String, Object> printToDispatch(Scope scope, long from, long to) {
		Map<String, Object> p = new HashMap<>();
		p.put("from", from);
		p.put("to", to);
		return jdbc.queryForMap(events(scope, p)
				+ "SELECT COUNT(*) AS plates, AVG((x.performed_at - x.printed_at) / 3600000.0) AS \"avgHours\" FROM ("
				+ "SELECT dp.performed_at, (SELECT MAX(pr.performed_at) FROM ev pr WHERE pr.uuid = dp.uuid "
				+ "AND pr.action = 'PRINTED' AND pr.performed_at <= dp.performed_at) AS printed_at "
				+ "FROM ev dp WHERE dp.action = 'DISPATCHED' AND dp.performed_at BETWEEN :from AND :to) x "
				+ "WHERE x.printed_at IS NOT NULL", p);
	}

	/** per vendor print stats: avg ready to printed hours, verified/rejected counts. */
	public List<Map<String, Object>> vendorPerformance(Scope scope, long from, long to) {
		Map<String, Object> p = new HashMap<>();
		p.put("from", from);
		p.put("to", to);
		String onlySelected = "";
		if (StringUtils.hasText(scope.getVendor())) {
			onlySelected = " AND performed_by = :vendor";
		}
		return jdbc.queryForList(events(scope, p)
				+ "SELECT performed_by AS \"vendorId\", MAX(performed_by_name) AS vendor, "
				+ "AVG((performed_at - prev_at) / 3600000.0) FILTER (WHERE action = 'PRINTED' AND prev_stage = 'READY') AS \"avgPrintHours\", "
				+ "COUNT(*) FILTER (WHERE action = 'PRINT_VERIFIED') AS verified, "
				+ "COUNT(*) FILTER (WHERE action LIKE 'REJECTED%') AS rejected "
				+ "FROM ev WHERE performed_at BETWEEN :from AND :to AND performed_by IS NOT NULL AND "
				+ "action IN ('PRINTED','PRINT_VERIFIED','REJECTED_REPRINT','REJECTED_REVALIDATE')" + onlySelected
				+ " GROUP BY performed_by ORDER BY verified DESC", p);
	}

	// ---------------------------------------------------------------- filter dropdowns

	public List<String> ulbOptions() {
		Map<String, Object> p = new HashMap<>();
		return jdbc.queryForList(plates(Scope.builder().build(), p)
				+ "SELECT DISTINCT tenant_id FROM plates WHERE stage <> 'NOT_READY' AND tenant_id IS NOT NULL ORDER BY 1",
				p, String.class);
	}

	public List<String> wardOptions(String tenantId) {
		Map<String, Object> p = new HashMap<>();
		return jdbc.queryForList(plates(Scope.builder().tenantId(tenantId).build(), p)
				+ "SELECT DISTINCT ward FROM plates WHERE stage <> 'NOT_READY' AND ward IS NOT NULL ORDER BY 1", p,
				String.class);
	}

	public List<String> batchOptions(String tenantId, int limit) {
		return batches(Scope.builder().tenantId(tenantId).build(), limit).stream()
				.map(r -> String.valueOf(r.get("batchNo"))).collect(java.util.stream.Collectors.toList());
	}

	public List<Map<String, Object>> vendorOptions(String tenantId) {
		Map<String, Object> p = new HashMap<>();
		String tf = "";
		if (StringUtils.hasText(tenantId)) {
			tf = " AND tenant_id = :tenantId";
			p.put("tenantId", tenantId);
		}
		return jdbc.queryForList("SELECT performed_by AS id, MAX(performed_by_name) AS name FROM eg_grbg_account_ddp_audit "
				+ "WHERE " + REAL_EVENTS + " AND performed_by IS NOT NULL AND action IN "
				+ "('PRINTED','PRINT_VERIFIED','REJECTED_REPRINT','REJECTED_REVALIDATE')" + tf
				+ " GROUP BY performed_by ORDER BY 2 NULLS LAST", p);
	}
}
