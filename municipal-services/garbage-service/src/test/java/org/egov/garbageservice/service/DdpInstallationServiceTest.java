package org.egov.garbageservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.garbageservice.model.DdpInstallationUpdateRequest;
import org.egov.garbageservice.repository.DdpAuditRepository;
import org.egov.garbageservice.repository.DdpInstallationRepository;
import org.egov.garbageservice.repository.GarbageAccountRepository;
import org.egov.garbageservice.util.ResponseInfoFactory;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assertions;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

class DdpInstallationServiceTest {

	private final DdpInstallationRepository repository = mock(DdpInstallationRepository.class);
	private final DdpAuditRepository audit = mock(DdpAuditRepository.class);
	private final DdpInstallationService service = new DdpInstallationService();

	@BeforeEach
	void setUp() {
		ReflectionTestUtils.setField(service, "installationRoles", Arrays.asList("DDP_VERIFIER", "GB_VERIFIER"));
		ReflectionTestUtils.setField(service, "installationRepository", repository);
		ReflectionTestUtils.setField(service, "ddpAuditRepository", audit);
		ReflectionTestUtils.setField(service, "garbageAccountRepository", mock(GarbageAccountRepository.class));
		ReflectionTestUtils.setField(service, "responseInfoFactory", new ResponseInfoFactory());
		when(repository.lockPlate(anyString(), anyString())).thenReturn(plate(true, "VERIFIED", false));
	}

	private static Map<String, Object> plate(boolean dispatched, String verification, boolean installed) {
		Map<String, Object> row = new HashMap<>();
		row.put("is_active", true);
		row.put("ddp_dispatched", dispatched);
		row.put("ulb_verification_status", verification);
		row.put("installation_done", installed);
		return row;
	}

	private static RequestInfo user(String userTenant, String roleCode, String roleTenant) {
		Role role = Role.builder().code(roleCode).tenantId(roleTenant).build();
		return RequestInfo.builder().userInfo(User.builder().uuid("u1").name("Official").tenantId(userTenant)
				.roles(Collections.singletonList(role)).build()).build();
	}

	private static DdpInstallationUpdateRequest.DdpInstallationUpdateRequestBuilder request() {
		return DdpInstallationUpdateRequest.builder().requestInfo(user("hp", "DDP_VERIFIER", "hp.A"))
				.tenantId("hp.A").uuid("p1").installationStatus("INSTALLED").latitude("31.1").longitude("77.1");
	}

	private static DdpInstallationUpdateRequest.DdpInstallationUpdateRequestBuilder rejection(String action) {
		return request().installationStatus("REJECTED").latitude(null).longitude(null)
				.installationRejectionAction(action).installationRejectionReason(" Damaged ");
	}

	private void assertRefused(String code, DdpInstallationUpdateRequest request) {
		CustomException e = Assertions.assertThrows(CustomException.class, () -> service.update(request));
		assertEquals(code, e.getCode());
		verify(repository, never()).markInstalled(any(), any(), any(), any(), any(), anyLong());
		verify(repository, never()).markRejected(any(), any(), any(), any(), any(), anyLong());
	}

	@Test
	void installsAndWritesHistoryBeforeChangingThePlate() {
		assertEquals("INSTALLED", service.update(request().build()).getInstallationStatus());
		InOrder order = inOrder(audit, repository);
		order.verify(audit).recordInstallation(eq("p1"), eq("INSTALLED"), isNull(), eq("INSTALLED"), isNull(),
				eq("31.1"), eq("77.1"), eq("u1"), eq("Official"), eq("DDP_VERIFIER"), anyLong());
		order.verify(repository).markInstalled(eq("p1"), eq("hp.A"), eq("31.1"), eq("77.1"), eq("u1"), anyLong());
	}

	@Test
	void rejectionSavesTrimmedReasonAndAction() {
		service.update(rejection("reprint").build());
		verify(repository).markRejected(eq("p1"), eq("hp.A"), eq("Damaged"), eq("REPRINT"), eq("u1"), anyLong());
	}

	@Test
	void allowsAUserWhoBelongsToTheUlbWithAStateLevelRole() {
		service.update(request().requestInfo(user("hp.A", "GB_VERIFIER", "hp")).build());
		verify(repository).markInstalled(any(), any(), any(), any(), any(), anyLong());
	}

	@Test
	void refusesOtherUlbsAndOtherRoles() {
		assertRefused("UNAUTHORIZED", request().requestInfo(user("hp.B", "DDP_VERIFIER", "hp.B")).build());
		assertRefused("UNAUTHORIZED", request().requestInfo(user("hp.A", "DDP_PRINT_VENDOR", "hp.A")).build());
		assertRefused("UNAUTHORIZED", request().requestInfo(user("hp", "UD_ADMIN", "hp")).build());
	}

	@Test
	void validatesTheRequest() {
		assertRefused("INVALID_REQUEST", request().tenantId("hp").build());
		assertRefused("INVALID_REQUEST", request().installationStatus("DONE").build());
		assertRefused("INVALID_REQUEST", rejection("SCRAP").build());
		assertRefused("INVALID_REQUEST", rejection("HOLD").installationRejectionReason("  ").build());
		assertRefused("INVALID_REQUEST", request().installationRejectionAction("HOLD").build());
		assertRefused("INVALID_LOCATION", request().latitude(null).build());
		assertRefused("INVALID_LOCATION", request().latitude("NaN").build());
		assertRefused("INVALID_LOCATION", request().longitude("181").build());
	}

	@Test
	void refusesPlatesThatAreNotAwaitingInstallation() {
		when(repository.lockPlate(anyString(), anyString())).thenReturn(null);
		assertRefused("PLATE_NOT_FOUND", request().build());
		when(repository.lockPlate(anyString(), anyString())).thenReturn(plate(true, "VERIFIED", true));
		assertRefused("PLATE_ALREADY_INSTALLED", request().build());
		when(repository.lockPlate(anyString(), anyString())).thenReturn(plate(false, "VERIFIED", false));
		assertRefused("PLATE_NOT_DISPATCHED", request().build());
		when(repository.lockPlate(anyString(), anyString())).thenReturn(plate(true, "REJECTED", false));
		assertRefused("PLATE_NOT_VERIFIED", request().build());
	}
}
