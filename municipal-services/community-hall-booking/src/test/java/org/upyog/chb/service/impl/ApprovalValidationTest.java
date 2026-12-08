package org.upyog.chb.service.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.upyog.chb.repository.CommunityHallBookingRepository;
import org.upyog.chb.web.models.BookingSlotDetail;
import org.upyog.chb.web.models.CommunityHallBookingDetail;
import org.upyog.chb.web.models.CommunityHallBookingUpdateStatusRequest;
import org.upyog.chb.web.models.workflow.ProcessInstance;

class ApprovalValidationTest {

	private final CommunityHallBookingRepository repository = mock(CommunityHallBookingRepository.class);
	private final CommunityHallBookingServiceImpl service = new CommunityHallBookingServiceImpl();

	ApprovalValidationTest() {
		ReflectionTestUtils.setField(service, "bookingRepository", repository);
	}

	private CommunityHallBookingDetail booking(String from, String to, String status) {
		BookingSlotDetail slot = BookingSlotDetail.builder().hallCode("H1").bookingDate(from).bookingToDate(to).build();
		return CommunityHallBookingDetail.builder().bookingId("id-1").bookingNo("BK-1").tenantId("hp.shimla")
				.communityHallCode("HALL").applicationStatus(status).bookingSlotDetails(Collections.singletonList(slot))
				.build();
	}

	private Map<String, Object> held(String from, String to) {
		Map<String, Object> m = new HashMap<>();
		m.put("bookingNo", "BK-0");
		m.put("bookingDate", from);
		m.put("bookingToDate", to);
		return m;
	}

	private void checkDates(CommunityHallBookingDetail b) {
		ReflectionTestUtils.invokeMethod(service, "validateNoApprovedBookingOnSameDates", b);
	}

	@Test
	void overlappingApprovedBookingBlocksApproval() {
		when(repository.getApprovedSlotsOfHall(eq("hp.shimla"), eq("HALL"), eq("H1"), eq("id-1")))
				.thenReturn(List.of(held("12-12-2030", "14-12-2030")));
		CustomException e = assertThrows(CustomException.class, () -> checkDates(booking("14-12-2030", "15-12-2030", "PENDING")));
		assertEquals("SLOT_ALREADY_BOOKED", e.getCode());
	}

	@Test
	void sameSingleDayBlocksApprovalEvenInIsoFormat() {
		when(repository.getApprovedSlotsOfHall(any(), any(), any(), any())).thenReturn(List.of(held("2030-12-12", "2030-12-12")));
		assertThrows(CustomException.class, () -> checkDates(booking("12-12-2030", "12-12-2030", "PENDING")));
	}

	@Test
	void adjacentDatesAreAllowed() {
		when(repository.getApprovedSlotsOfHall(any(), any(), any(), any())).thenReturn(List.of(held("12-12-2030", "13-12-2030")));
		assertDoesNotThrow(() -> checkDates(booking("14-12-2030", "15-12-2030", "PENDING")));
	}

	@Test
	void alreadyApprovedCannotBeApprovedAgain() {
		CustomException e = assertThrows(CustomException.class, () -> ReflectionTestUtils.invokeMethod(service,
				"validateStatusUpdate", booking("12-12-2030", "12-12-2030", "APPROVED"), "APPROVE"));
		assertEquals("BOOKING_ALREADY_APPROVED", e.getCode());
	}

	@Test
	void rejectedOrCancelledCannotBeApprovedOrActedOn() {
		assertThrows(CustomException.class, () -> ReflectionTestUtils.invokeMethod(service, "validateStatusUpdate",
				booking("12-12-2030", "12-12-2030", "REJECTED"), "APPROVE"));
		assertThrows(CustomException.class, () -> ReflectionTestUtils.invokeMethod(service, "validateStatusUpdate",
				booking("12-12-2030", "12-12-2030", "CANCELLED"), "CANCEL"));
	}

	@Test
	void pastBookingCannotBeApproved() {
		String yesterday = LocalDate.now().minusDays(1).format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy"));
		CustomException e = assertThrows(CustomException.class, () -> ReflectionTestUtils.invokeMethod(service,
				"validateStatusUpdate", booking(yesterday, yesterday, "PENDING"), "APPROVE"));
		assertEquals("BOOKING_DATE_PASSED", e.getCode());
	}

	@Test
	void missingBookingNoOrActionIsRejectedUpFront() {
		assertEquals("INVALID_BOOKING_CODE", assertThrows(CustomException.class,
				() -> service.updateStatus(new CommunityHallBookingUpdateStatusRequest())).getCode());
		CommunityHallBookingUpdateStatusRequest noAction = new CommunityHallBookingUpdateStatusRequest();
		noAction.setBookingNo("BK-1");
		noAction.setWorkflow(new ProcessInstance());
		assertEquals("INVALID_WORKFLOW_ACTION", assertThrows(CustomException.class, () -> service.updateStatus(noAction)).getCode());
	}

	@Test
	void unknownBookingIsAClearErrorNotAnIndexError() {
		when(repository.getBookingDetails(any())).thenReturn(Collections.emptyList());
		CommunityHallBookingUpdateStatusRequest r = new CommunityHallBookingUpdateStatusRequest();
		r.setBookingNo("NOPE");
		ProcessInstance wf = new ProcessInstance();
		wf.setAction("APPROVE");
		r.setWorkflow(wf);
		assertEquals("INVALID_BOOKING_CODE", assertThrows(CustomException.class, () -> service.updateStatus(r)).getCode());
	}

	@Test
	void creationIsBlockedOnDatesHeldByAnotherBooking() {
		when(repository.getActiveSlotsOfHall(eq("hp.shimla"), eq("HALL"), eq("H1"), eq(""))).thenReturn(List.of(held("12-12-2031", "default_value")));
		CommunityHallBookingDetail b = booking("12-12-2031", "12-12-2031", null);
		b.setBookingId(null);
		CustomException e = assertThrows(CustomException.class, () -> ReflectionTestUtils.invokeMethod(service, "validateNoActiveBookingOnSameDates", b));
		assertEquals("SLOT_ALREADY_BOOKED", e.getCode());
		assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateNoActiveBookingOnSameDates", booking("13-12-2031", "13-12-2031", null)));
	}

	@Test
	void creationForAPastDateIsRejected() {
		String yesterday = LocalDate.now().minusDays(1).format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy"));
		assertEquals("BOOKING_DATE_PASSED", assertThrows(CustomException.class, () -> ReflectionTestUtils.invokeMethod(service,
				"validateNoActiveBookingOnSameDates", booking(yesterday, yesterday, null))).getCode());
	}

	@Test
	void concurrentApprovalLosesTheRaceWithAClearMessageAndFreesItsOwnRows() {
		org.mockito.Mockito.doThrow(new org.springframework.dao.DuplicateKeyException("pk")).when(repository)
				.lockApprovedDates(any(), any(), any(), any(), any());
		CustomException e = assertThrows(CustomException.class, () -> ReflectionTestUtils.invokeMethod(service, "lockApprovedDates", booking("12-12-2030", "13-12-2030", "PENDING")));
		assertEquals("SLOT_ALREADY_BOOKED", e.getCode());
		org.mockito.Mockito.verify(repository, org.mockito.Mockito.atLeast(2)).releaseApprovedDates("BK-1");
	}

	@Test
	void approvalClaimsEveryDayOfARangeOnce() {
		ReflectionTestUtils.invokeMethod(service, "lockApprovedDates", booking("30-12-2030", "02-01-2031", "PENDING"));
		org.mockito.ArgumentCaptor<java.util.Collection<LocalDate>> days = org.mockito.ArgumentCaptor.forClass(java.util.Collection.class);
		org.mockito.Mockito.verify(repository).lockApprovedDates(eq("hp.shimla"), eq("HALL"), eq("H1"), eq("BK-1"), days.capture());
		assertEquals(4, days.getValue().size());
	}

	@Test
	void forwardStepKeepsBookingAndSlotStatus() {
		org.upyog.chb.service.EnrichmentService enrichment = new org.upyog.chb.service.EnrichmentService();
		CommunityHallBookingDetail b = booking("12-12-2030", "12-12-2030", "PENDING");
		b.setBookingStatus("PENDING_FOR_PAYMENT");
		b.getBookingSlotDetails().get(0).setStatus("PENDING_FOR_PAYMENT");
		ProcessInstance wf = new ProcessInstance();
		wf.setAction("FORWARD_TO_APPROVER");
		b.setWorkflow(wf);
		org.egov.common.contract.request.User user = new org.egov.common.contract.request.User();
		user.setUuid("u");
		org.egov.common.contract.request.RequestInfo info = new org.egov.common.contract.request.RequestInfo();
		info.setUserInfo(user);
		enrichment.enrichUpdateBookingRequest(org.upyog.chb.web.models.CommunityHallBookingRequest.builder().requestInfo(info).hallsBookingApplication(b).build(),
				org.upyog.chb.enums.BookingStatusEnum.BOOKED);
		assertEquals("PENDING_FOR_PAYMENT", b.getBookingStatus());
		assertEquals("PENDING_FOR_PAYMENT", b.getBookingSlotDetails().get(0).getStatus());
		wf.setAction("APPROVE");
		enrichment.enrichUpdateBookingRequest(org.upyog.chb.web.models.CommunityHallBookingRequest.builder().requestInfo(info).hallsBookingApplication(b).build(),
				org.upyog.chb.enums.BookingStatusEnum.BOOKED);
		assertEquals("BOOKED", b.getBookingStatus());
		assertEquals("BOOKED", b.getBookingSlotDetails().get(0).getStatus());
	}
}
