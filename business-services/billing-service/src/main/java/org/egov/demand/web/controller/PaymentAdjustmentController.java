package org.egov.demand.web.controller;

import javax.validation.Valid;

import org.egov.common.contract.response.ResponseInfo;
import org.egov.demand.paymentadjustment.model.PaymentAdjustment;
import org.egov.demand.paymentadjustment.model.PaymentAdjustmentRequest;
import org.egov.demand.paymentadjustment.model.PaymentAdjustmentResponse;
import org.egov.demand.service.PaymentAdjustmentService;
import org.egov.demand.web.contract.factory.ResponseFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/paymentadjustment")
public class PaymentAdjustmentController {

	@Autowired
	private PaymentAdjustmentService paymentAdjustmentService;

	@Autowired
	private ResponseFactory responseFactory;

	/**
	 * API to create a manual payment adjustment (credit) against a consumer's
	 * demand, for correcting a double payment, a payment collected against the
	 * wrong consumer, or a previous-portal balance.
	 */
	@PostMapping("/_create")
	@ResponseBody
	public ResponseEntity<?> create(@RequestBody @Valid PaymentAdjustmentRequest paymentAdjustmentRequest) {

		PaymentAdjustment paymentAdjustment = paymentAdjustmentService.create(paymentAdjustmentRequest);

		ResponseInfo responseInfo = responseFactory.getResponseInfo(paymentAdjustmentRequest.getRequestInfo(),
				HttpStatus.CREATED);
		PaymentAdjustmentResponse response = PaymentAdjustmentResponse.builder()
				.responseInfo(responseInfo)
				.paymentAdjustment(paymentAdjustment)
				.build();
		return new ResponseEntity<>(response, HttpStatus.CREATED);
	}
}
