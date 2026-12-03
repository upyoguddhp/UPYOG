package org.egov.garbageservice.model;

import java.util.List;
import org.egov.common.contract.response.ResponseInfo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One page of plates waiting to be installed. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DdpInstallationSearchResponse {

	private ResponseInfo responseInfo;

	private List<DdpPendingPlate> plates;

	private Long totalCount;

}
