package org.egov.demand.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.egov.demand.model.AuditDetails;
import org.egov.demand.paymentadjustment.model.PaymentAdjustment;
import org.egov.demand.repository.rowmapper.PaymentAdjustmentRowMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/**
 * Persists a {@link PaymentAdjustment} raised against a consumerCode for
 * which no open demand exists yet (status PENDING), and consumes it onto the
 * next demand created for that consumerCode (status CONSUMED).
 */
@Repository
public class PaymentAdjustmentRepository {

	private static final String STATUS_PENDING = "PENDING";

	public static final String INSERT_QUERY = "INSERT INTO egbs_payment_adjustment"
			+ " (id, tenantid, businessservice, consumercode, amount, taxheadmastercode, sourcetype, reason,"
			+ " sourcereference, status, consumeddemandid, createdby, createdtime, lastmodifiedby, lastmodifiedtime)"
			+ " VALUES (:id, :tenantid, :businessservice, :consumercode, :amount, :taxheadmastercode, :sourcetype,"
			+ " :reason, :sourcereference, :status, :consumeddemandid, :createdby, :createdtime, :lastmodifiedby, :lastmodifiedtime);";

	public static final String SEARCH_PENDING_QUERY = "SELECT id, tenantid, businessservice, consumercode, amount,"
			+ " taxheadmastercode, sourcetype, reason, sourcereference, status, consumeddemandid, createdby,"
			+ " createdtime, lastmodifiedby, lastmodifiedtime FROM egbs_payment_adjustment"
			+ " WHERE tenantid = :tenantid AND businessservice = :businessservice"
			+ " AND consumercode IN (:consumercodes) AND status = :status;";

	public static final String MARK_CONSUMED_QUERY = "UPDATE egbs_payment_adjustment SET status = :status,"
			+ " consumeddemandid = :consumeddemandid, lastmodifiedby = :lastmodifiedby, lastmodifiedtime = :lastmodifiedtime"
			+ " WHERE id = :id;";

	@Autowired
	private NamedParameterJdbcTemplate namedJdbcTemplate;

	@Autowired
	private PaymentAdjustmentRowMapper rowMapper;

	@Transactional
	public void savePendingAdjustment(PaymentAdjustment adjustment) {

		namedJdbcTemplate.update(INSERT_QUERY, getInsertSqlParameter(adjustment));
	}

	public List<PaymentAdjustment> getPendingAdjustments(String tenantId, String businessService,
			Set<String> consumerCodes) {

		if (CollectionUtils.isEmpty(consumerCodes))
			return new ArrayList<>();

		MapSqlParameterSource paramSource = new MapSqlParameterSource();
		paramSource.addValue("tenantid", tenantId);
		paramSource.addValue("businessservice", businessService);
		paramSource.addValue("consumercodes", consumerCodes);
		paramSource.addValue("status", STATUS_PENDING);

		return namedJdbcTemplate.query(SEARCH_PENDING_QUERY, paramSource, rowMapper);
	}

	@Transactional
	public void markConsumed(List<PaymentAdjustment> consumedAdjustments) {

		if (CollectionUtils.isEmpty(consumedAdjustments))
			return;

		List<MapSqlParameterSource> paramSources = new ArrayList<>();
		for (PaymentAdjustment adjustment : consumedAdjustments) {

			AuditDetails auditDetails = adjustment.getAuditDetails();
			MapSqlParameterSource paramSource = new MapSqlParameterSource();
			paramSource.addValue("id", adjustment.getId());
			paramSource.addValue("status", adjustment.getStatus());
			paramSource.addValue("consumeddemandid", adjustment.getDemandId());
			paramSource.addValue("lastmodifiedby", auditDetails.getLastModifiedBy());
			paramSource.addValue("lastmodifiedtime", auditDetails.getLastModifiedTime());
			paramSources.add(paramSource);
		}

		namedJdbcTemplate.batchUpdate(MARK_CONSUMED_QUERY, paramSources.toArray(new MapSqlParameterSource[0]));
	}

	private MapSqlParameterSource getInsertSqlParameter(PaymentAdjustment adjustment) {

		AuditDetails auditDetails = adjustment.getAuditDetails();
		MapSqlParameterSource paramSource = new MapSqlParameterSource();
		paramSource.addValue("id", adjustment.getId());
		paramSource.addValue("tenantid", adjustment.getTenantId());
		paramSource.addValue("businessservice", adjustment.getBusinessService());
		paramSource.addValue("consumercode", adjustment.getConsumerCode());
		paramSource.addValue("amount", adjustment.getAmount());
		paramSource.addValue("taxheadmastercode", adjustment.getTaxHeadMasterCode());
		paramSource.addValue("sourcetype", adjustment.getSourceType());
		paramSource.addValue("reason", adjustment.getReason());
		paramSource.addValue("sourcereference", adjustment.getSourceReference());
		paramSource.addValue("status", adjustment.getStatus());
		paramSource.addValue("consumeddemandid", adjustment.getDemandId());
		paramSource.addValue("createdby", auditDetails.getCreatedBy());
		paramSource.addValue("createdtime", auditDetails.getCreatedTime());
		paramSource.addValue("lastmodifiedby", auditDetails.getLastModifiedBy());
		paramSource.addValue("lastmodifiedtime", auditDetails.getLastModifiedTime());

		return paramSource;
	}
}
