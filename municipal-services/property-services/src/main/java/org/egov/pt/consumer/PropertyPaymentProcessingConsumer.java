package org.egov.pt.consumer;

import java.util.HashMap;
import java.util.Map;

import org.egov.pt.models.PaymentDetailUpdateRequest;
import org.egov.pt.models.PaymentProcessingUpdateRequest;
import org.egov.pt.repository.PropertyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class PropertyPaymentProcessingConsumer {

	@Autowired
	private ObjectMapper objectMapper;
	
	@Autowired
	private PropertyRepository propertyRepository;

	@KafkaListener(topics = { "property-payment-processing" })
	public void paymentProcessingUpdate(HashMap<String, Object> record) {
		PaymentProcessingUpdateRequest request = objectMapper.convertValue(record,PaymentProcessingUpdateRequest.class);
		Map<String, Object> additionalDetails = (Map<String, Object>) record.get("AddiitonalDetails");
		String transactionDate = null;

	    if (additionalDetails != null) {
	        transactionDate = (String) additionalDetails.get("transactionDate");
	    }
		propertyRepository.updatePaymentProcessing(request.getBillId(), request.isPaymentProcessing(), request.getTxnAmount(), transactionDate);
	}
	
	@KafkaListener(topics = { "property-payment-details-update" })
	public void paymentDetailsUpdate(HashMap<String, Object> record) {
		PaymentDetailUpdateRequest request = objectMapper.convertValue(record,PaymentDetailUpdateRequest.class);
		Map<String, Object> additionalDetails = (Map<String, Object>) record.get("AdditionalDetails");
		String transactionDate = null;

		if (additionalDetails != null) {
			transactionDate = (String) additionalDetails.get("transactionDate");
		}
		if (request.getBillIds() != null && !request.getBillIds().isEmpty()) {
			propertyRepository.updatePaymentDetailsInTracker(request.getPaymentMode(), transactionDate,request.getBillIds(), request.getPaymentTxnId());
		}
	}
}
