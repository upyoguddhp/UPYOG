package org.egov.garbageservice.model;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A ULB-verified, dispatched plate: still waiting to be installed, or
 * already installed/rejected - see installationStatus (PENDING, INSTALLED,
 * or REJECTED).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DdpPendingPlate {

	private String uuid;

	private String garbageId;

	/** property the garbage account is mapped to: acc.property_id, falling back to acc.system_property_id when that's empty */
	private String propertyId;

	/** property-services id the garbage account is linked to, regardless of whether property_id is set */
	private String systemPropertyId;

	private String applicationNo;

	private String ownerName;

	private String address;

	private String ward;

	private String batchNo;

	private String installationStatus;

	private Long installationDate;

	private String installationRejectionReason;

	private String installationRejectionAction;

}
