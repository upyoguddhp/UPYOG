package org.egov.demand.repository.rowmapper;

import java.sql.ResultSet;
import java.sql.SQLException;

import org.egov.demand.model.AuditDetails;
import org.egov.demand.paymentadjustment.model.PaymentAdjustment;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

@Component
public class PaymentAdjustmentRowMapper implements RowMapper<PaymentAdjustment> {

	@Override
	public PaymentAdjustment mapRow(ResultSet rs, int rowNum) throws SQLException {

		AuditDetails auditDetails = AuditDetails.builder()
				.createdBy(rs.getString("createdby"))
				.createdTime(rs.getLong("createdtime"))
				.lastModifiedBy(rs.getString("lastmodifiedby"))
				.lastModifiedTime(rs.getLong("lastmodifiedtime"))
				.build();

		return PaymentAdjustment.builder()
				.id(rs.getString("id"))
				.tenantId(rs.getString("tenantid"))
				.businessService(rs.getString("businessservice"))
				.consumerCode(rs.getString("consumercode"))
				.amount(rs.getBigDecimal("amount"))
				.taxHeadMasterCode(rs.getString("taxheadmastercode"))
				.sourceType(rs.getString("sourcetype"))
				.reason(rs.getString("reason"))
				.sourceReference(rs.getString("sourcereference"))
				.status(rs.getString("status"))
				.demandId(rs.getString("consumeddemandid"))
				.auditDetails(auditDetails)
				.build();
	}
}
