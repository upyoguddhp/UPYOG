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
	 * Every eg_grbg_account_ddp row belonging to the user's garbage
	 * accounts, regardless of workflow stage - a general-purpose plate
	 * details lookup, not scoped to one stage like the installation-pending
	 * search is.
	 */
	private static final String FIND_BY_USER_UUID = "SELECT CAST(acc.garbage_id AS VARCHAR) AS garbage_id, "
			+ "acc.tenant_id AS tenant_id, acc.system_property_id AS system_property_id, "
			+ "COALESCE(acc.property_id, acc.system_property_id) AS property_id "
			+ "FROM eg_grbg_account acc JOIN eg_grbg_account_ddp d ON d.garbage_account_uuid = acc.uuid "
			+ "WHERE acc.user_uuid = :userUuid AND COALESCE(acc.is_active, true)";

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
