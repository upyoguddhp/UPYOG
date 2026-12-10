package org.egov.garbageservice.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.egov.common.contract.request.RequestInfo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Digital door plate details for every garbage account of the logged-in
 * user (RequestInfo.userInfo.uuid) - a citizen can have more than one
 * garbage account, so this returns one DdpPlateDetail per account.
 */
@AllArgsConstructor
@Data
@Builder
@NoArgsConstructor
public class DdpPlateDetailsRequest {

	@JsonProperty("RequestInfo")
	private RequestInfo requestInfo;

	/** Optional: when set, restricts the accounts searched to this ULB. */
	private String tenantId;
}
