package org.egov.digitaldoorplate.model;

import org.egov.common.contract.response.ResponseInfo;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Counts of eg_grbg_account_ddp rows per DDP workflow status.
 */
@AllArgsConstructor
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DdpStatusCountResponse {

	@JsonProperty("ResponseInfo")
	private ResponseInfo responseInfo;

	/** is_ready_for_printing = true */
	private Long isReadyForPrinting;

	/** ddp_print_verified = true */
	private Long ddpPrintVerified;

	/** vendor considers the plate print-verified: ddp_print_verified = true (or vendor_print_verified = 'VERIFIED'), excluding plates currently stuck in a vendor rejection */
	private Long vendorPrintVerified;

	/** vendor_print_verified = 'REJECTED' */
	private Long vendorPrintRejected;

	/** ddp_dispatched = true */
	private Long ddpDispatched;

	/** ulb_verified = true */
	private Long ulbVerified;

	/** ulb_verification_status = 'VERIFIED' */
	private Long ulbVerificationVerified;

	/** ulb_verified = true but not currently VERIFIED (so blocked/rejected at the ULB end), excluding plates that have since been installed */
	private Long ulbVerificationRejected;

	/** installation_done = true */
	private Long installationDone;

	/** dispatched and acted on by the ULB (ulb_verified), not installed yet (includes plates whose installation was rejected) */
	private Long installationPending;

	/** installation_status = 'REJECTED' (the plate may since have been reprinted) */
	private Long installationRejected;

	/** eg_grbg_ddp_dispatch rows with status = 'INITIATED', optionally filtered by ulb. */
	private Long dispatchBatchesInitiated;

	/** eg_grbg_ddp_dispatch rows with status = 'SUBMITTED', optionally filtered by ulb. */
	private Long dispatchBatchesSubmitted;

	/** eg_grbg_ddp_dispatch rows with status = 'RECEIVED', optionally filtered by ulb. */
	private Long dispatchBatchesReceived;
}
