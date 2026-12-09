package org.egov.digitaldoorplate.controller;

import org.egov.digitaldoorplate.model.DoorPlateActionRequest;
import org.egov.digitaldoorplate.model.DoorPlateDdpWorkflowRequest;
import org.egov.digitaldoorplate.model.DoorPlateDdpWorkflowResponse;
import org.egov.digitaldoorplate.model.DoorPlateQrVerifyRequest;
import org.egov.digitaldoorplate.model.DoorPlateQrVerifyResponse;
import org.egov.digitaldoorplate.model.DoorPlateRequest;
import org.egov.digitaldoorplate.model.DoorPlateResponse;
import org.egov.digitaldoorplate.model.SearchCriteriaDoorPlateRequest;
import org.egov.digitaldoorplate.service.DoorPlateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping("/door-plate")
public class DoorPlateController {

	@Autowired
	private DoorPlateService doorPlateService;

	@PostMapping("/_generate")
	public ResponseEntity<DoorPlateResponse> generate(@RequestBody DoorPlateRequest doorPlateRequest) {
		return ResponseEntity.ok(doorPlateService.generate(doorPlateRequest));
	}

	@PostMapping("/_verifyPrint")
	public ResponseEntity<DoorPlateResponse> verifyPrint(@RequestBody DoorPlateActionRequest actionRequest) {
		return ResponseEntity.ok(doorPlateService.verifyPrint(actionRequest));
	}

	@PostMapping("/_install")
	public ResponseEntity<DoorPlateResponse> install(@RequestBody DoorPlateActionRequest actionRequest) {
		return ResponseEntity.ok(doorPlateService.install(actionRequest));
	}

	@PostMapping("/_search")
	public ResponseEntity<DoorPlateResponse> search(
			@RequestBody SearchCriteriaDoorPlateRequest searchCriteriaDoorPlateRequest) {
		return ResponseEntity.ok(doorPlateService.search(searchCriteriaDoorPlateRequest));
	}

	/**
	 * Verifies the owner/property snapshot scanned from a printed door plate's
	 * QR code against the current live record, to check whether the record was
	 * updated in the system after the QR code was generated.
	 */
	@PostMapping("/_verifyQr")
	public ResponseEntity<DoorPlateQrVerifyResponse> verifyQr(
			@RequestBody DoorPlateQrVerifyRequest doorPlateQrVerifyRequest) {
		return ResponseEntity.ok(doorPlateService.verifyQrData(doorPlateQrVerifyRequest));
	}

	/**
	 * Single endpoint for every DDP workflow role update on the garbage
	 * account uuid resolved from {@code /_verifyQr}: vendor print
	 * verification, ULB verification, or installation + lat/long. Each caller
	 * (vendor/ULB official/installer) only sets the field(s) relevant to its
	 * own role.
	 */
	@PostMapping("/_updateDdpWorkflow")
	public ResponseEntity<DoorPlateDdpWorkflowResponse> updateDdpWorkflow(
			@RequestBody DoorPlateDdpWorkflowRequest doorPlateDdpWorkflowRequest) {
		return ResponseEntity.ok(doorPlateService.updateDdpWorkflow(doorPlateDdpWorkflowRequest));
	}

	/**
	 * Counts of DDP plates per workflow status (ready for printing, vendor
	 * print-verified/rejected, dispatched, ULB-verified/rejected, installed)
	 * from eg_grbg_account_ddp, optionally scoped to one ULB.
	 */
	@PostMapping("/_ddpStatusCount")
	public ResponseEntity<org.egov.digitaldoorplate.model.DdpStatusCountResponse> ddpStatusCount(
			@RequestBody org.egov.digitaldoorplate.model.DdpStatusCountRequest request) {
		return ResponseEntity.ok(doorPlateService.getDdpStatusCounts(request));
	}

	@org.springframework.beans.factory.annotation.Autowired
	private org.egov.digitaldoorplate.service.DdpDashboardService ddpDashboardService;

	/**
	 * Role-scoped DDP dashboard data (vendor / ULB official / state admin):
	 * lifecycle stage cards plus the panels of that role's dashboard.
	 */
	@PostMapping("/dashboard/_search")
	public ResponseEntity<org.egov.digitaldoorplate.model.DdpDashboardResponse> dashboardSearch(
			@RequestBody org.egov.digitaldoorplate.model.DdpDashboardRequest request) {
		return ResponseEntity.ok(ddpDashboardService.search(request));
	}
}
