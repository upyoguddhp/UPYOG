package org.egov.garbageservice.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PaymentDetailUpdateRequest {

	@JsonProperty("PaymentMode")
	private String paymentMode;
	
	@JsonProperty("PaymentTxnId")
	private String paymentTxnId;

	 private List<String> billIds;
}
