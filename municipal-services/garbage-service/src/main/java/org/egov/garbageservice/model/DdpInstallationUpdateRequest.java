package org.egov.garbageservice.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.egov.common.contract.request.RequestInfo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The outcome of one installation visit. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DdpInstallationUpdateRequest {

	@JsonProperty("RequestInfo")
	private RequestInfo requestInfo;

	private String tenantId;

	private String uuid;

	/** INSTALLED or REJECTED */
	private String installationStatus;

	private String installationRejectionReason;

	/** REPRINT, REVALIDATE or HOLD */
	private String installationRejectionAction;

	/** Mandatory for INSTALLED */
	private String latitude;

	private String longitude;

}
