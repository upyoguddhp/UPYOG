package org.egov.garbageservice.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.egov.garbageservice.model.DdpPendingPlate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/** SQL for the installation step of a door plate. */
@Repository
public class DdpInstallationRepository {

	/** Row locks make a second, concurrent outcome wait and then see the first one. */
	private static final String LOCK_PLATE = "SELECT d.ddp_dispatched, d.ulb_verification_status, d.installation_done, "
			+ "acc.is_active FROM eg_grbg_account_ddp d JOIN eg_grbg_account acc ON acc.uuid = d.garbage_account_uuid "
			+ "WHERE acc.uuid = :uuid AND acc.tenant_id = :tenantId FOR UPDATE OF d, acc";

	private static final String TOUCH_ACCOUNT = "UPDATE eg_grbg_account SET last_modified_by = :userUuid, "
			+ "last_modified_date = :now WHERE uuid = :uuid AND tenant_id = :tenantId";

	private static final String MARK_INSTALLED = "UPDATE eg_grbg_account_ddp SET installation_status = 'INSTALLED', "
			+ "installation_date = :now, installation_rejection_reason = NULL, installation_rejection_action = NULL, "
			+ "installation_done = true, ddp_latitude = :latitude, ddp_longitude = :longitude "
			+ "WHERE garbage_account_uuid = :uuid";

	private static final String SET_REJECTION = "UPDATE eg_grbg_account_ddp SET installation_status = 'REJECTED', "
			+ "installation_date = :now, installation_rejection_reason = :reason, installation_rejection_action = :action";

	/** Takes the plate back to the start of printing so the vendor can print and dispatch it again. */
	private static final String RESTART_PRINT_CYCLE = ", vendor_print_verified = NULL, ddp_print_verified = false, "
			+ "ddp_printing_done = false, ddp_dispatched = false, ddp_dispatch_date = NULL, batch_no = NULL, "
			+ "ulb_verified = false, ulb_verification_status = NULL";

	private static final String WHERE_PLATE = " WHERE garbage_account_uuid = :uuid";

	private static final String REQUIRE_DATA_VERIFICATION = "UPDATE eg_grbg_account SET ddp_verified = false "
			+ "WHERE uuid = :uuid AND tenant_id = :tenantId";

	/**
	 * Every ULB-verified, dispatched plate of the tenant, regardless of
	 * installation_done - installed/rejected plates stay in this list (with
	 * their status) instead of disappearing once acted on.
	 */
	private static final String PENDING_FROM = " FROM eg_grbg_account_ddp d "
			+ "JOIN eg_grbg_account acc ON acc.uuid = d.garbage_account_uuid "
			+ "LEFT JOIN LATERAL (SELECT a.address1, a.address2, a.ward_name FROM eg_grbg_address a "
			+ "WHERE a.garbage_id = acc.garbage_id ORDER BY a.is_active DESC NULLS LAST LIMIT 1) ad ON true "
			+ "LEFT JOIN LATERAL (SELECT p.application_no FROM eg_grbg_application p "
			+ "WHERE p.garbage_id = acc.garbage_id LIMIT 1) app ON true "
			+ "WHERE acc.tenant_id = :tenantId AND COALESCE(acc.is_active, true) "
			+ "AND COALESCE(d.ddp_dispatched, false) AND UPPER(COALESCE(d.ulb_verification_status, '')) = 'VERIFIED'";

	/**
	 * owner_name, address and ward are not selected here - eg_grbg_account.name
	 * and eg_grbg_address are not necessarily the property's; all three are
	 * enriched from property-services by system_property_id in
	 * DdpInstallationService#enrichFromProperty. ad/eg_grbg_address stays
	 * joined only to drive the ward filter/search below, which must run in
	 * SQL against the paginated set, before any property-services call.
	 */
	private static final String PENDING_COLUMNS = "SELECT acc.uuid AS uuid, CAST(acc.garbage_id AS VARCHAR) AS garbage_id, "
			+ "COALESCE(acc.property_id, acc.system_property_id) AS property_id, acc.system_property_id AS system_property_id, "
			+ "app.application_no AS application_no, "
			+ "d.batch_no, COALESCE(UPPER(d.installation_status), 'PENDING') AS installation_status, "
			+ "d.installation_date, d.installation_rejection_reason, d.installation_rejection_action";

	@Autowired
	private NamedParameterJdbcTemplate namedParameterJdbcTemplate;

	/** Locks and returns the plate, or null when this ULB has no such plate. Needs an open transaction. */
	public Map<String, Object> lockPlate(String uuid, String tenantId) {
		Map<String, Object> params = new HashMap<>();
		params.put("uuid", uuid);
		params.put("tenantId", tenantId);
		List<Map<String, Object>> rows = namedParameterJdbcTemplate.queryForList(LOCK_PLATE, params);
		return rows.isEmpty() ? null : rows.get(0);
	}

	public void markInstalled(String uuid, String tenantId, String latitude, String longitude, String userUuid,
			long now) {
		Map<String, Object> params = params(uuid, tenantId, userUuid, now);
		params.put("latitude", latitude);
		params.put("longitude", longitude);
		namedParameterJdbcTemplate.update(MARK_INSTALLED, params);
		namedParameterJdbcTemplate.update(TOUCH_ACCOUNT, params);
	}

	/** @param action REPRINT, REVALIDATE or HOLD */
	public void markRejected(String uuid, String tenantId, String reason, String action, String userUuid, long now) {
		Map<String, Object> params = params(uuid, tenantId, userUuid, now);
		params.put("reason", reason);
		params.put("action", action);
		StringBuilder sql = new StringBuilder(SET_REJECTION);
		if ("REPRINT".equals(action)) {
			sql.append(RESTART_PRINT_CYCLE)
					.append(", is_ready_for_printing = true, reprint_count = COALESCE(reprint_count, 0) + 1");
		} else if ("REVALIDATE".equals(action)) {
			sql.append(RESTART_PRINT_CYCLE)
					.append(", is_ready_for_printing = false, revalidate_count = COALESCE(revalidate_count, 0) + 1");
		}
		namedParameterJdbcTemplate.update(sql.append(WHERE_PLATE).toString(), params);
		if ("REVALIDATE".equals(action)) {
			// otherwise the ready-for-printing job would pick the uncorrected data up again
			namedParameterJdbcTemplate.update(REQUIRE_DATA_VERIFICATION, params);
		}
		namedParameterJdbcTemplate.update(TOUCH_ACCOUNT, params);
	}

	public List<DdpPendingPlate> findPending(String tenantId, String ward, String searchText, int limit, int offset) {
		Map<String, Object> params = new HashMap<>();
		String filter = pendingFilter(tenantId, ward, searchText, params);
		params.put("limit", limit);
		params.put("offset", offset);
		// plates not visited yet come first, then the longest waiting
		return namedParameterJdbcTemplate.query(PENDING_COLUMNS + filter
				+ " ORDER BY d.installation_date ASC NULLS FIRST, d.ddp_dispatch_date ASC NULLS LAST, acc.garbage_id "
				+ "LIMIT :limit OFFSET :offset", params, new BeanPropertyRowMapper<>(DdpPendingPlate.class));
	}

	public long countPending(String tenantId, String ward, String searchText) {
		Map<String, Object> params = new HashMap<>();
		String filter = pendingFilter(tenantId, ward, searchText, params);
		Long count = namedParameterJdbcTemplate.queryForObject("SELECT COUNT(*)" + filter, params, Long.class);
		return count == null ? 0 : count;
	}

	private String pendingFilter(String tenantId, String ward, String searchText, Map<String, Object> params) {
		StringBuilder sql = new StringBuilder(PENDING_FROM);
		params.put("tenantId", tenantId);
		if (StringUtils.hasText(ward)) {
			sql.append(" AND ad.ward_name = :ward");
			params.put("ward", ward);
		}
		if (StringUtils.hasText(searchText)) {
			sql.append(" AND (CAST(acc.garbage_id AS VARCHAR) ILIKE :search OR app.application_no ILIKE :search "
					+ "OR acc.name ILIKE :search OR ad.address1 ILIKE :search OR d.batch_no ILIKE :search)");
			String literal = searchText.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
			params.put("search", "%" + literal + "%");
		}
		return sql.toString();
	}

	private Map<String, Object> params(String uuid, String tenantId, String userUuid, long now) {
		Map<String, Object> params = new HashMap<>();
		params.put("uuid", uuid);
		params.put("tenantId", tenantId);
		params.put("userUuid", userUuid);
		params.put("now", now);
		return params;
	}
}
