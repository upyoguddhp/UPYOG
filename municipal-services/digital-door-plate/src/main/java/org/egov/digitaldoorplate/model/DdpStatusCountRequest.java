package org.egov.digitaldoorplate.model;

import org.egov.common.contract.request.RequestInfo;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@AllArgsConstructor
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
public class DdpStatusCountRequest {

	@JsonProperty("RequestInfo")
	private RequestInfo requestInfo;

	/**
	 * Optional for a vendor (or any other non-ULB role): when set, every
	 * count is restricted to this ULB - plate counts via
	 * eg_grbg_account.tenant_id, dispatch-batch counts via
	 * eg_grbg_ddp_dispatch.ulb; left unset, counts are global. For a ULB
	 * official (DoorPlateService#isUlbUser), this is always overridden with
	 * their own ULB - they can never see another ULB's counts regardless of
	 * what is sent here.
	 */
	private String ulb;
}
