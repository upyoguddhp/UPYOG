package org.egov.garbageservice.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One garbage account's digital door plate details, enriched from
 * property-services: owner name/mobile and the property's ward/address, not
 * the garbage account's own copies of those fields.
 */
@AllArgsConstructor
@Data
@Builder
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DdpPlateDetail {

	private String garbageId;

	private String ulb;

	private String propertyId;

	/** eg_pt_owner's generic name field (User.name), not propertyOwnerName. */
	private String ownerName;

	/** eg_pt_owner's mobile number, as returned by property-services' /property/_search. */
	private String mobileNumber;

	/** property.address.additionalDetails -> wardNumber */
	private String ward;

	/** property.address.additionalDetails -> propertyAddress */
	private String address;
}
