package org.egov.digitaldoorplate.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.egov.digitaldoorplate.repository.DdpDashboardRepository.Scope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/**
 * Read-only queries behind the state level garbage collection, billing and
 * collector attendance charts. With no ULB in the scope every query groups by
 * ULB; with a ULB it groups by ward (or by collector for attendance), which is
 * what the drill-down shows.
 */
@Repository
public class DdpOperationsRepository {

	private static final String NO_WARD = "Not set";

	@Autowired
	private NamedParameterJdbcTemplate jdbc;

	private static boolean byWard(Scope scope) {
		return StringUtils.hasText(scope.getTenantId());
	}

	private static String key(Scope scope, String ulbColumn, String wardColumn) {
		return byWard(scope) ? wardColumn : ulbColumn;
	}

	/** garbage ids of the scope with the ward of their latest address. */
	private String accounts(Scope scope, Map<String, Object> p) {
		StringBuilder filter = new StringBuilder();
		if (StringUtils.hasText(scope.getTenantId())) {
			filter.append(" AND a.tenant_id = :tenantId");
			p.put("tenantId", scope.getTenantId());
		}
		if (StringUtils.hasText(scope.getWard())) {
			filter.append(" AND ad.ward_name = :ward");
			p.put("ward", scope.getWard());
		}
		return "WITH acc AS (SELECT a.uuid, a.tenant_id, COALESCE(NULLIF(TRIM(ad.ward_name),''),'" + NO_WARD + "') AS ward "
				+ "FROM eg_grbg_account a LEFT JOIN LATERAL (SELECT x.ward_name FROM eg_grbg_address x "
				+ "WHERE x.garbage_id = a.garbage_id ORDER BY x.is_active DESC NULLS LAST LIMIT 1) ad ON true "
				+ "WHERE COALESCE(a.is_active,true)" + filter + ") ";
	}

	/** total garbage ids, ids visited and ids collected inside [from,to], per ULB or ward. */
	public List<Map<String, Object>> collection(Scope scope, long from, long to) {
		Map<String, Object> p = new HashMap<>();
		p.put("from", from);
		p.put("to", to);
		String k = key(scope, "acc.tenant_id", "acc.ward");
		String tenant = "";
		if (byWard(scope)) {
			tenant = " AND c.tenant_id = :tenantId";
		}
		return jdbc.queryForList(accounts(scope, p)
				+ ", col AS (SELECT c.garbage_account_uuid AS uuid, BOOL_OR(COALESCE(c.is_collected,true)) AS collected "
				+ "FROM eg_ddp_garbage_collection c WHERE COALESCE(c.is_active,true) AND c.collection_time BETWEEN :from AND :to"
				+ tenant + " GROUP BY c.garbage_account_uuid) "
				+ "SELECT " + k + " AS key, COUNT(*) AS \"totalIds\", COUNT(col.uuid) AS visited, "
				+ "COUNT(*) FILTER (WHERE col.collected) AS collected "
				+ "FROM acc LEFT JOIN col ON col.uuid = acc.uuid GROUP BY " + k + " ORDER BY " + k, p);
	}

	/** houses allotted to collectors, per ULB or ward. */
	public List<Map<String, Object>> allotted(Scope scope) {
		Map<String, Object> p = new HashMap<>();
		String where = "";
		if (byWard(scope)) {
			where = " AND m.tenant_id = :tenantId";
			p.put("tenantId", scope.getTenantId());
		}
		if (StringUtils.hasText(scope.getWard())) {
			where += " AND TRIM(m.ward_number) = :ward";
			p.put("ward", scope.getWard());
		}
		String k = key(scope, "m.tenant_id", "TRIM(m.ward_number)");
		return jdbc.queryForList("SELECT " + k + " AS key, SUM(COALESCE(m.no_of_house_alloted,0)) AS allotted "
				+ "FROM eg_ddp_garbage_collector_mapping m WHERE COALESCE(m.is_active,true)" + where
				+ " GROUP BY " + k, p);
	}

	/**
	 * One row per ULB or ward: the latest bill of every garbage account that was
	 * generated inside [from,to] (cancelled and expired bills are left out), with the
	 * amount billed and the amount collected on it. A paid or advance-paid bill counts
	 * in full, a partly paid bill by its adjusted amount.
	 */
	public List<Map<String, Object>> billing(Scope scope, long from, long to) {
		Map<String, Object> p = new HashMap<>();
		p.put("from", from);
		p.put("to", to);
		StringBuilder filter = new StringBuilder();
		if (byWard(scope)) {
			filter.append(" AND t.tenant_id = :tenantId");
			p.put("tenantId", scope.getTenantId());
		}
		if (StringUtils.hasText(scope.getWard())) {
			filter.append(" AND TRIM(t.ward) = :ward");
			p.put("ward", scope.getWard());
		}
		String k = key(scope, "b.tenant_id", "b.ward");
		return jdbc.queryForList("WITH b AS (SELECT DISTINCT ON (t.tenant_id, t.grbg_application_id) t.tenant_id, "
				+ "COALESCE(NULLIF(TRIM(t.ward),''),'" + NO_WARD + "') AS ward, bl.id AS bill_id, UPPER(COALESCE(bl.status,'ACTIVE')) AS status "
				+ "FROM eg_grbg_bill_tracker t JOIN egbs_bill_v1 bl ON bl.id = t.bill_id AND bl.tenantid = t.tenant_id "
				+ "WHERE t.created_time BETWEEN :from AND :to AND COALESCE(bl.iscancelled,false) = false "
				+ "AND UPPER(COALESCE(bl.status,'ACTIVE')) NOT IN ('CANCELLED','EXPIRED')" + filter
				+ " ORDER BY t.tenant_id, t.grbg_application_id, t.created_time DESC), "
				+ "amt AS (SELECT bd.billid, bd.tenantid, SUM(COALESCE(bad.amount,0)) AS amount, "
				+ "SUM(COALESCE(bad.adjustedamount,0)) AS adjusted FROM egbs_billdetail_v1 bd "
				+ "JOIN egbs_billaccountdetail_v1 bad ON bad.billdetail = bd.id AND bad.tenantid = bd.tenantid "
				+ "WHERE (bd.billid, bd.tenantid) IN (SELECT bill_id, tenant_id FROM b) GROUP BY bd.billid, bd.tenantid), "
				+ "x AS (SELECT b.tenant_id, b.ward, b.status, COALESCE(amt.amount,0) AS amount, "
				+ "CASE WHEN b.status IN ('PAID','ADVANCE_PAID') THEN COALESCE(amt.amount,0) "
				+ "WHEN b.status = 'PARTIALLY_PAID' THEN LEAST(COALESCE(amt.adjusted,0), COALESCE(amt.amount,0)) ELSE 0 END AS paid "
				+ "FROM b LEFT JOIN amt ON amt.billid = b.bill_id AND amt.tenantid = b.tenant_id) "
				+ "SELECT " + k.replace("b.", "x.") + " AS key, COUNT(*) AS bills, "
				+ "COUNT(*) FILTER (WHERE status IN ('PAID','ADVANCE_PAID')) AS \"paidBills\", "
				+ "COALESCE(SUM(amount),0) AS billed, COALESCE(SUM(paid),0) AS collected FROM x GROUP BY "
				+ k.replace("b.", "x.") + " ORDER BY " + k.replace("b.", "x."), p);
	}

	/** collectors registered per ULB, with the days they were on duty inside [from,to]. */
	public List<Map<String, Object>> attendanceByUlb(Scope scope, long from, long to, String zone) {
		Map<String, Object> p = attendanceParams(scope, from, to, zone);
		return jdbc.queryForList("WITH col AS (" + COLLECTORS + "), days AS (" + DUTY_DAYS + ") "
				+ "SELECT col.tenant_id AS key, COUNT(*) AS registered, "
				+ "COUNT(*) FILTER (WHERE COALESCE(d.days,0) > 0) AS \"presentCollectors\", "
				+ "COALESCE(SUM(d.days),0) AS \"dutyDays\", "
				+ "COUNT(*) FILTER (WHERE d.today) AS \"onDutyToday\" "
				+ "FROM col LEFT JOIN days d ON d.staff_uuid = col.user_uuid AND d.tenant_id = col.tenant_id "
				+ "GROUP BY col.tenant_id ORDER BY col.tenant_id", p);
	}

	/** every collector of one ULB with the days on duty inside [from,to]. */
	public List<Map<String, Object>> attendanceCollectors(Scope scope, long from, long to, String zone) {
		Map<String, Object> p = attendanceParams(scope, from, to, zone);
		return jdbc.queryForList("WITH col AS (" + COLLECTORS + "), days AS (" + DUTY_DAYS + ") "
				+ "SELECT col.name, col.mobile, COALESCE(d.days,0) AS \"dutyDays\", d.last_day AS \"lastDutyDate\", "
				+ "COALESCE(d.today,false) AS \"onDutyToday\" FROM col "
				+ "LEFT JOIN days d ON d.staff_uuid = col.user_uuid AND d.tenant_id = col.tenant_id "
				+ "ORDER BY COALESCE(d.days,0) DESC, col.name", p);
	}

	/** collectors on duty per calendar day, with the number of registered collectors. */
	public List<Map<String, Object>> attendanceTrend(Scope scope, long from, long to, String zone) {
		Map<String, Object> p = attendanceParams(scope, from, to, zone);
		return jdbc.queryForList("WITH col AS (" + COLLECTORS + ") "
				+ "SELECT TO_CHAR(a.duty_date, 'YYYY-MM-DD') AS day, COUNT(DISTINCT a.staff_uuid) AS present "
				+ "FROM eg_ddp_attendance a JOIN col ON col.user_uuid = a.staff_uuid AND col.tenant_id = a.tenant_id "
				+ "WHERE COALESCE(a.is_active,true) AND a.duty_date BETWEEN "
				+ "(TO_TIMESTAMP(:from / 1000.0) AT TIME ZONE :zone)::date AND (TO_TIMESTAMP(:to / 1000.0) AT TIME ZONE :zone)::date "
				+ "GROUP BY a.duty_date ORDER BY a.duty_date", p);
	}

	public Number registeredCollectors(Scope scope, long from, long to, String zone) {
		Map<String, Object> p = attendanceParams(scope, from, to, zone);
		return jdbc.queryForObject("WITH col AS (" + COLLECTORS + ") SELECT COUNT(*) FROM col", p, Long.class);
	}

	/** active collectors, each with the user that logs in for them (when one is mapped). */
	private static final String COLLECTORS = "SELECT c.uuid, c.tenant_id, c.collector_name AS name, c.mobile_number AS mobile, "
			+ "(SELECT m.collector_user_uuid FROM eg_ddp_garbage_collector_mapping m WHERE m.collector_uuid = c.uuid "
			+ "AND COALESCE(m.is_active,true) AND m.collector_user_uuid IS NOT NULL LIMIT 1) AS user_uuid "
			+ "FROM eg_ddp_garbage_collector c WHERE COALESCE(c.is_active,true) "
			+ "AND (CAST(:tenantId AS VARCHAR) IS NULL OR c.tenant_id = :tenantId)";

	/** days on duty per staff member inside the period, and whether they are on duty today. */
	private static final String DUTY_DAYS = "SELECT a.staff_uuid, a.tenant_id, COUNT(DISTINCT a.duty_date) AS days, "
			+ "TO_CHAR(MAX(a.duty_date), 'YYYY-MM-DD') AS last_day, "
			+ "BOOL_OR(a.duty_date = (NOW() AT TIME ZONE :zone)::date) AS today "
			+ "FROM eg_ddp_attendance a WHERE COALESCE(a.is_active,true) AND a.duty_date BETWEEN "
			+ "(TO_TIMESTAMP(:from / 1000.0) AT TIME ZONE :zone)::date AND (TO_TIMESTAMP(:to / 1000.0) AT TIME ZONE :zone)::date "
			+ "AND (CAST(:tenantId AS VARCHAR) IS NULL OR a.tenant_id = :tenantId) GROUP BY a.staff_uuid, a.tenant_id";

	private Map<String, Object> attendanceParams(Scope scope, long from, long to, String zone) {
		Map<String, Object> p = new HashMap<>();
		p.put("from", from);
		p.put("to", to);
		p.put("zone", zone);
		p.put("tenantId", StringUtils.hasText(scope.getTenantId()) ? scope.getTenantId() : null);
		return p;
	}
}
