package org.egov.garbageservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One eg_grbg_account_ddp row belonging to a user's garbage account, before
 * owner/ward/address enrichment from property-services. Not exposed in any
 * API response.
 */
@AllArgsConstructor
@Data
@Builder
@NoArgsConstructor
public class DdpPlateRaw {

	private String applicationNo;

	private String ulb;

	private String tenantId;

	private String systemPropertyId;

	/**
	 * Display property id: the garbage account's own property_id, falling
	 * back to system_property_id when that's empty.
	 */
	private String propertyId;
}
