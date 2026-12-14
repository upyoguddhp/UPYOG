package org.egov.garbageservice.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.egov.garbageservice.model.DdpPlateRaw;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/** SQL backing the digital door plate details API. */
@Repository
public class DdpPlateRepository {

	/**
	 * Verified plates belonging to the user's active garbage accounts
	 * that are linked to a system property.
	 */
	private static final String FIND_BY_USER_UUID = "SELECT app.application_no, addr.ulb_name AS ulb, "
			+ "acc.tenant_id AS tenant_id, acc.system_property_id AS system_property_id, "
			+ "COALESCE(acc.property_id, acc.system_property_id) AS property_id "
			+ "FROM eg_grbg_account acc JOIN eg_grbg_account_ddp d ON d.garbage_account_uuid = acc.uuid "
			+ "LEFT JOIN LATERAL (SELECT a.application_no FROM eg_grbg_application a "
			+ "WHERE a.garbage_id = acc.garbage_id AND a.application_no IS NOT NULL "
			+ "ORDER BY a.application_no DESC LIMIT 1) app ON true "
			+ "LEFT JOIN LATERAL (SELECT a.ulb_name FROM eg_grbg_address a "
			+ "WHERE a.garbage_id = acc.garbage_id AND a.ulb_name IS NOT NULL "
			+ "ORDER BY a.is_active DESC NULLS LAST, a.uuid LIMIT 1) addr ON true "
			+ "WHERE acc.user_uuid = :userUuid AND COALESCE(acc.is_active, true) "
			+ "AND acc.ddp_verified IS TRUE AND acc.system_property_id ~ '[^[:space:]]'";

	@Autowired
	private NamedParameterJdbcTemplate namedParameterJdbcTemplate;

	public List<DdpPlateRaw> findByUserUuid(String userUuid, String tenantId) {
		Map<String, Object> params = new HashMap<>();
		params.put("userUuid", userUuid);
		StringBuilder sql = new StringBuilder(FIND_BY_USER_UUID);
		if (StringUtils.hasText(tenantId)) {
			sql.append(" AND acc.tenant_id = :tenantId");
			params.put("tenantId", tenantId);
		}
		return namedParameterJdbcTemplate.query(sql.toString(), params, new BeanPropertyRowMapper<>(DdpPlateRaw.class));
	}
}
