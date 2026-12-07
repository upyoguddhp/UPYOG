package org.egov.garbageservice.service;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.garbageservice.model.DdpInstallationSearchRequest;
import org.egov.garbageservice.model.DdpInstallationSearchResponse;
import org.egov.garbageservice.model.DdpInstallationUpdateRequest;
import org.egov.garbageservice.model.DdpInstallationUpdateResponse;
import org.egov.garbageservice.repository.DdpAuditRepository;
import org.egov.garbageservice.repository.DdpInstallationRepository;
import org.egov.garbageservice.repository.GarbageAccountRepository;
import org.egov.garbageservice.util.GrbgConstants;
import org.egov.garbageservice.util.ResponseInfoFactory;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Last step of the door plate lifecycle: a ULB official installs a verified
 * plate on the property, or rejects it with a reason and the next action.
 */
@Service
public class DdpInstallationService {

	private static final String INSTALLED = "INSTALLED";
	private static final String REJECTED = "REJECTED";
	private static final List<String> ACTIONS = Arrays.asList("REPRINT", "REVALIDATE", "HOLD");
	private static final int MAX_REASON_LENGTH = 500;
	private static final int DEFAULT_LIMIT = 10;
	private static final int MAX_LIMIT = 100;

	@Value("${ddp.installation.roles:DDP_VERIFIER,DDP_SUPERVISOR,GB_VERIFIER}")
	private List<String> installationRoles;

	@Autowired
	private DdpInstallationRepository installationRepository;

	@Autowired
	private DdpAuditRepository ddpAuditRepository;

	@Autowired
	private GarbageAccountRepository garbageAccountRepository;

	@Autowired
	private ResponseInfoFactory responseInfoFactory;

	public DdpInstallationSearchResponse searchPending(DdpInstallationSearchRequest request) {
		if (null == request) {
			throw new CustomException("INVALID_REQUEST", "Request body is mandatory.");
		}
		requireOfficial(request.getRequestInfo(), request.getTenantId());
		int limit = null == request.getLimit() || request.getLimit() < 1 ? DEFAULT_LIMIT
				: Math.min(request.getLimit(), MAX_LIMIT);
		int offset = null == request.getOffset() ? 0 : Math.max(request.getOffset(), 0);
		return DdpInstallationSearchResponse.builder()
				.responseInfo(responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true))
				.plates(installationRepository.findPending(request.getTenantId(), request.getWard(),
						request.getSearchText(), limit, offset))
				.totalCount(installationRepository.countPending(request.getTenantId(), request.getWard(),
						request.getSearchText()))
				.build();
	}

	@Transactional
	public DdpInstallationUpdateResponse update(DdpInstallationUpdateRequest request) {
		if (null == request) {
			throw new CustomException("INVALID_REQUEST", "Request body is mandatory.");
		}
		List<String> roles = requireOfficial(request.getRequestInfo(), request.getTenantId());
		if (!StringUtils.hasText(request.getUuid())) {
			throw new CustomException("INVALID_REQUEST", "Uuid of the plate is mandatory.");
		}
		String status = upper(request.getInstallationStatus());
		if (!INSTALLED.equals(status) && !REJECTED.equals(status)) {
			throw new CustomException("INVALID_REQUEST", "installationStatus must be INSTALLED or REJECTED.");
		}
		boolean installed = INSTALLED.equals(status);
		String action = upper(request.getInstallationRejectionAction());
		String reason = null == request.getInstallationRejectionReason() ? ""
				: request.getInstallationRejectionReason().trim();
		String latitude = null;
		String longitude = null;
		if (installed) {
			if (!action.isEmpty() || !reason.isEmpty()) {
				throw new CustomException("INVALID_REQUEST",
						"A rejection reason or action cannot be sent for an installed plate.");
			}
			latitude = coordinate(request.getLatitude(), 90, "latitude");
			longitude = coordinate(request.getLongitude(), 180, "longitude");
		} else {
			if (!ACTIONS.contains(action)) {
				throw new CustomException("INVALID_REQUEST",
						"installationRejectionAction must be REPRINT, REVALIDATE or HOLD.");
			}
			if (reason.isEmpty() || reason.length() > MAX_REASON_LENGTH) {
				throw new CustomException("INVALID_REQUEST",
						"A rejection reason of up to " + MAX_REASON_LENGTH + " characters is mandatory.");
			}
		}

		Map<String, Object> plate = installationRepository.lockPlate(request.getUuid(), request.getTenantId());
		requireAwaitingInstallation(plate);

		String userUuid = request.getRequestInfo().getUserInfo().getUuid();
		long now = System.currentTimeMillis();
		String previousStage = ddpAuditRepository.currentStage(request.getUuid());
		// history first: it copies the batch number, which a reprint or data correction clears
		ddpAuditRepository.recordInstallation(request.getUuid(), auditAction(status, action), previousStage,
				toStage(status, action), installed ? null : reason, latitude, longitude, userUuid,
				request.getRequestInfo().getUserInfo().getName(), String.join(",", roles), now);
		if (installed) {
			installationRepository.markInstalled(request.getUuid(), request.getTenantId(), latitude, longitude,
					userUuid, now);
		} else {
			installationRepository.markRejected(request.getUuid(), request.getTenantId(), reason, action, userUuid,
					now);
		}
		garbageAccountRepository.insertDdpActionHistory(request.getUuid(), request.getTenantId(),
				GrbgConstants.ACTOR_ROLE_DDP_VERIFIER,
				details(status, installed ? null : action, installed ? null : reason, latitude, longitude), userUuid,
				now);

		return DdpInstallationUpdateResponse.builder()
				.responseInfo(responseInfoFactory.createResponseInfoFromRequestInfo(request.getRequestInfo(), true))
				.uuid(request.getUuid()).installationStatus(status).installationDate(now)
				.installationRejectionAction(installed ? null : action).build();
	}

	/**
	 * The signed-in user must hold an installation role for this ULB, either on a
	 * role of that ULB or by belonging to it. Returns the matching role codes.
	 */
	private List<String> requireOfficial(RequestInfo requestInfo, String tenantId) {
		User user = null == requestInfo ? null : requestInfo.getUserInfo();
		if (null == user || !StringUtils.hasText(user.getUuid())) {
			throw new CustomException("INVALID_REQUEST", "UserInfo is missing in the RequestInfo.");
		}
		if (!StringUtils.hasText(tenantId) || !tenantId.contains(".")) {
			throw new CustomException("INVALID_REQUEST", "A ULB tenantId is mandatory.");
		}
		List<Role> held = null == user.getRoles() ? java.util.Collections.emptyList()
				: user.getRoles().stream().filter(r -> null != r && installationRoles.contains(r.getCode()))
						.collect(Collectors.toList());
		boolean belongs = tenantId.equals(user.getTenantId());
		List<String> codes = held.stream().filter(r -> belongs || tenantId.equals(r.getTenantId())).map(Role::getCode)
				.distinct().collect(Collectors.toList());
		if (codes.isEmpty()) {
			throw new CustomException("UNAUTHORIZED", "You are not allowed to manage plate installation for this ULB.");
		}
		return codes;
	}

	private void requireAwaitingInstallation(Map<String, Object> plate) {
		if (null == plate || Boolean.FALSE.equals(plate.get("is_active"))) {
			throw new CustomException("PLATE_NOT_FOUND", "No active door plate was found for this ULB.");
		}
		if (Boolean.TRUE.equals(plate.get("installation_done"))) {
			throw new CustomException("PLATE_ALREADY_INSTALLED", "This plate is already installed.");
		}
		if (!Boolean.TRUE.equals(plate.get("ddp_dispatched"))) {
			throw new CustomException("PLATE_NOT_DISPATCHED", "This plate has not been dispatched.");
		}
		if (!"VERIFIED".equalsIgnoreCase((String) plate.get("ulb_verification_status"))) {
			throw new CustomException("PLATE_NOT_VERIFIED", "This plate has not been verified by the ULB.");
		}
	}

	private static String upper(String value) {
		return null == value ? "" : value.trim().toUpperCase(Locale.ROOT);
	}

	private static String coordinate(String value, int bound, String name) {
		try {
			double number = Double.parseDouble(null == value ? "" : value.trim());
			if (Math.abs(number) <= bound) {
				return value.trim();
			}
		} catch (NumberFormatException e) {
			// reported below
		}
		throw new CustomException("INVALID_LOCATION", "A valid " + name + " is mandatory to mark a plate installed.");
	}

	private static String auditAction(String status, String action) {
		if (INSTALLED.equals(status)) {
			return INSTALLED;
		}
		return "HOLD".equals(action) ? "INSTALL_HOLD" : "INSTALL_REJECTED_" + action;
	}

	private static String toStage(String status, String action) {
		if (INSTALLED.equals(status)) {
			return INSTALLED;
		}
		if ("REPRINT".equals(action)) {
			return "READY";
		}
		return "REVALIDATE".equals(action) ? "NOT_READY" : "RECEIVED";
	}

	private static String details(String status, String action, String reason, String latitude, String longitude) {
		Map<String, Object> details = new LinkedHashMap<>();
		Map<String, Object> values = new HashMap<>();
		values.put("installationStatus", status);
		values.put("installationRejectionAction", action);
		values.put("installationRejectionReason", reason);
		values.put("ddpLatitude", latitude);
		values.put("ddpLongitude", longitude);
		values.forEach((key, value) -> {
			if (null != value) {
				details.put(key, value);
			}
		});
		try {
			return new ObjectMapper().writeValueAsString(details);
		} catch (JsonProcessingException e) {
			throw new CustomException("HISTORY_ERROR", "Unable to record the installation history.");
		}
	}
}
