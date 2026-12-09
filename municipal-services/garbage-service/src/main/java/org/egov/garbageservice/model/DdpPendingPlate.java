package org.egov.garbageservice.model;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A verified plate that is not installed yet. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DdpPendingPlate {

	private String uuid;

	private String garbageId;

	/** property the garbage account is mapped to */
	private String propertyId;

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
