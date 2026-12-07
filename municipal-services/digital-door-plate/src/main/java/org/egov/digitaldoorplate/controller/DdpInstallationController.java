package org.egov.digitaldoorplate.controller;

import java.util.Map;

import org.egov.digitaldoorplate.service.DdpInstallationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Installation of door plates at the citizen's property, the last step of the DDP lifecycle. */
@RestController
@RequestMapping("/door-plate")
public class DdpInstallationController {

	@Autowired
	private DdpInstallationService ddpInstallationService;

	/** Plates of one ULB that are waiting to be installed. */
	@PostMapping("/_searchPendingInstallation")
	public ResponseEntity<Map<String, Object>> searchPending(@RequestBody Map<String, Object> request) {
		return ResponseEntity.ok(ddpInstallationService.searchPending(request));
	}

	/** Records one installation visit: installed, or rejected with a reason and next action. */
	@PostMapping("/_updateInstallation")
	public ResponseEntity<Map<String, Object>> update(@RequestBody Map<String, Object> request) {
		return ResponseEntity.ok(ddpInstallationService.update(request));
	}
}
