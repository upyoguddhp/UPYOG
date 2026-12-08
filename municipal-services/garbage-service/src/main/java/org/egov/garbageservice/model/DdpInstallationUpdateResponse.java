package org.egov.garbageservice.model;

import org.egov.common.contract.response.ResponseInfo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The saved installation outcome. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DdpInstallationUpdateResponse {

	private ResponseInfo responseInfo;

	private String uuid;

	private String installationStatus;

	private Long installationDate;

	private String installationRejectionAction;

}
