package org.egov.garbageservice.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.egov.common.contract.request.RequestInfo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Plates of one ULB that are waiting to be installed. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DdpInstallationSearchRequest {

	@JsonProperty("RequestInfo")
	private RequestInfo requestInfo;

	private String tenantId;

	private String ward;

	/** matches garbage id, application number, owner name, address or batch number */
	private String searchText;

	private Integer limit;

	private Integer offset;

}
