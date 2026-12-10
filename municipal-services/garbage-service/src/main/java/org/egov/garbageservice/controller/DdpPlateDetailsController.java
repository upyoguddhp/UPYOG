package org.egov.garbageservice.controller;

import org.egov.garbageservice.model.DdpPlateDetailsRequest;
import org.egov.garbageservice.model.DdpPlateDetailsResponse;
import org.egov.garbageservice.service.DdpPlateDetailsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ddp-plate")
public class DdpPlateDetailsController {

	@Autowired
	private DdpPlateDetailsService service;

	/**
	 * Digital door plate details (owner name/mobile, ward, address - all
	 * from property-services) for every garbage account of the logged-in
	 * user.
	 */
	@PostMapping("/_search")
	public ResponseEntity<DdpPlateDetailsResponse> search(@RequestBody DdpPlateDetailsRequest request) {
		return ResponseEntity.ok(service.search(request));
	}
}
