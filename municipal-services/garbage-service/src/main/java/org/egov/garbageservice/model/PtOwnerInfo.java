package org.egov.garbageservice.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Trimmed view of an owner entry inside property-services' Property JSON;
 * only the fields needed for the DDP printing search are declared, the rest
 * are ignored.
 */
@AllArgsConstructor
@Data
@Builder
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PtOwnerInfo {

	/**
	 * The owner's display name is stored under eg_pt_owner's
	 * propertyOwnerName column (not the generic "name" inherited from User),
	 * so that's the field the DDP printing search reads for OwnerName.
	 */
	private String propertyOwnerName;

	/**
	 * The generic name inherited from User (not eg_pt_owner's own
	 * propertyOwnerName column above) - read by DdpPlateDetailsService for
	 * the DDP plate details API, per that endpoint's own naming choice.
	 */
	private String name;

	private Boolean isPrimaryOwner;

	/**
	 * property-services' /property/_search overwrites owners[].mobileNumber
	 * with egov-user's stored number during enrichment rather than reading
	 * eg_pt_owner.mobile_number directly, so it may not be the owner's own
	 * number. Most DDP features therefore fetch mobile number separately
	 * (see {@code GarbageAccountRepository.getOwnerMobileNumbersBySystemPropertyIds}).
	 * DdpPlateDetailsService reads it from here anyway, by its own choice.
	 */
	private String mobileNumber;
}
