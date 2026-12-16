package org.egov.demand.paymentadjustment.model;

import java.math.BigDecimal;

import javax.validation.constraints.NotNull;

import org.egov.demand.model.AuditDetails;
import org.hibernate.validator.constraints.SafeHtml;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Represents a manually raised correction that reduces the due amount on a
 * consumer's outstanding demand - used to credit a double payment, a payment
 * collected against the wrong consumer, or a balance carried over from a
 * previous (non-DIGIT) portal, against the correct consumer code.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentAdjustment {

	@JsonProperty("id")
	private String id;

	@SafeHtml
	@NotNull
	@JsonProperty("tenantId")
	private String tenantId;

	@SafeHtml
	@NotNull
	@JsonProperty("businessService")
	private String businessService;

	@SafeHtml
	@NotNull
	@JsonProperty("consumerCode")
	private String consumerCode;

	@NotNull
	@JsonProperty("amount")
	private BigDecimal amount;

	@SafeHtml
	@JsonProperty("sourceType")
	private String sourceType;

	@SafeHtml
	@NotNull
	@JsonProperty("reason")
	private String reason;

	@SafeHtml
	@JsonProperty("sourceReference")
	private String sourceReference;

	@JsonProperty("demandId")
	private String demandId;

	@JsonProperty("taxHeadMasterCode")
	private String taxHeadMasterCode;

	/**
	 * APPLIED - adjusted against an already-existing demand immediately.
	 * PENDING - no open demand existed yet (e.g. a legacy-portal credit raised
	 * before the first bill is generated in the new system); held here and
	 * applied automatically as a credit line on the next demand created for
	 * this consumerCode.
	 */
	@JsonProperty("status")
	private String status;

	@JsonProperty("auditDetails")
	private AuditDetails auditDetails;
}
