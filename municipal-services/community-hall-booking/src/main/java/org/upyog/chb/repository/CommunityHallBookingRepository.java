package org.upyog.chb.repository;

import java.util.List;

import javax.validation.Valid;

import org.upyog.chb.web.models.CommunityHallBookingDetail;
import org.upyog.chb.web.models.CommunityHallBookingRequest;
import org.upyog.chb.web.models.CommunityHallBookingSearchCriteria;
import org.upyog.chb.web.models.CommunityHallSlotAvailabilityDetail;
import org.upyog.chb.web.models.CommunityHallSlotSearchCriteria;
import org.upyog.chb.web.models.User;

public interface CommunityHallBookingRepository {

	void saveCommunityHallBooking(CommunityHallBookingRequest bookingRequest);
	
	void saveCommunityHallBookingInit(CommunityHallBookingRequest bookingRequest);

	List<CommunityHallBookingDetail> getBookingDetails(CommunityHallBookingSearchCriteria bookingSearchCriteria);

	void updateBooking(@Valid CommunityHallBookingRequest communityHallsBookingRequest);

	List<CommunityHallSlotAvailabilityDetail> getCommunityHallSlotAvailability(
			CommunityHallSlotSearchCriteria criteria);
	
	List<CommunityHallSlotAvailabilityDetail> getBookingCodeSlots(String code);
	
	/**
	 * Slots of other, already approved bookings of the same hall that are still booked.
	 * Each row has bookingNo, bookingDate and bookingToDate.
	 */
	List<java.util.Map<String, Object>> getApprovedSlotsOfHall(String tenantId, String communityHallCode,
			String hallCode, String excludeBookingId);

	/** Slots other bookings of the hall hold or are about to hold (booked or waiting for payment), not rejected or cancelled. */
	List<java.util.Map<String, Object>> getActiveSlotsOfHall(String tenantId, String communityHallCode,
			String hallCode, String excludeBookingId);

	/**
	 * Claims every given day of the hall for the booking in one statement. Fails with
	 * {@link org.springframework.dao.DuplicateKeyException} when any day is held by another booking.
	 */
	void lockApprovedDates(String tenantId, String communityHallCode, String hallCode, String bookingNo,
			java.util.Collection<java.time.LocalDate> days);

	/** Frees the days an approved booking held (on reject, cancel, or a failed approval). */
	void releaseApprovedDates(String bookingNo);

	/** Booking that holds the day, for the clash message. */
	String getApprovedDateHolder(String tenantId, String communityHallCode, String hallCode, java.time.LocalDate day);

	String getApproverName(String UlbName);
	void updateSlotStatusToAvailable(CommunityHallBookingRequest communityHallsBookingRequest );
}
