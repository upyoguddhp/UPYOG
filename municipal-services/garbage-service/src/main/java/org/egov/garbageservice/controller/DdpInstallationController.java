package org.egov.garbageservice.controller;

import org.egov.garbageservice.model.DdpInstallationSearchRequest;
import org.egov.garbageservice.model.DdpInstallationSearchResponse;
import org.egov.garbageservice.model.DdpInstallationUpdateRequest;
import org.egov.garbageservice.model.DdpInstallationUpdateResponse;
import org.egov.garbageservice.service.DdpInstallationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/garbage-accounts")
public class DdpInstallationController {

	@Autowired
	private DdpInstallationService service;

	@PostMapping("/_searchDdpPendingInstallation")
	public ResponseEntity<DdpInstallationSearchResponse> searchPending(
			@RequestBody DdpInstallationSearchRequest request) {
		return ResponseEntity.ok(service.searchPending(request));
	}

	@PostMapping("/_updateDdpInstallation")
	public ResponseEntity<DdpInstallationUpdateResponse> update(@RequestBody DdpInstallationUpdateRequest request) {
		return ResponseEntity.ok(service.update(request));
	}
}
