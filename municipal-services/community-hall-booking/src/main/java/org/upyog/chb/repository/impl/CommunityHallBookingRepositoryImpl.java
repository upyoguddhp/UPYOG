package org.upyog.chb.repository.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.validation.Valid;

import org.apache.commons.lang.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.upyog.chb.config.CommunityHallBookingConfiguration;
import org.upyog.chb.kafka.producer.Producer;
import org.upyog.chb.repository.CommunityHallBookingRepository;
import org.upyog.chb.repository.querybuilder.CommunityHallBookingQueryBuilder;
import org.upyog.chb.repository.rowmapper.BookingSlotDetailRowmapper;
import org.upyog.chb.repository.rowmapper.CommunityHallBookingRowmapper;
import org.upyog.chb.repository.rowmapper.CommunityHallSlotAvailabilityRowMapper;
import org.upyog.chb.repository.rowmapper.DocumentDetailsRowMapper;
import org.upyog.chb.repository.rowmapper.UserDetailMapper;
import org.upyog.chb.util.CommunityHallBookingUtil;
import org.upyog.chb.web.models.BookingSlotDetail;
import org.upyog.chb.web.models.CommunityHallBookingInitDetail;
import org.upyog.chb.web.models.CommunityHallBookingDetail;
import org.upyog.chb.web.models.CommunityHallBookingRequest;
import org.upyog.chb.web.models.CommunityHallBookingRequestInit;
import org.upyog.chb.web.models.CommunityHallBookingSearchCriteria;
import org.upyog.chb.web.models.CommunityHallSlotAvailabilityDetail;
import org.upyog.chb.web.models.CommunityHallSlotSearchCriteria;
import org.upyog.chb.web.models.DocumentDetail;
import org.upyog.chb.web.models.User;
import org.upyog.chb.web.models.collection.Bill.StatusEnum;

import lombok.extern.slf4j.Slf4j;

@Repository
@Slf4j
public class CommunityHallBookingRepositoryImpl implements CommunityHallBookingRepository {

	@Autowired
	private Producer producer;
	@Autowired
	private CommunityHallBookingConfiguration bookingConfiguration;
	@Autowired
	private CommunityHallBookingQueryBuilder queryBuilder;
	@Autowired
	private CommunityHallBookingRowmapper bookingRowmapper;
	@Autowired
	private BookingSlotDetailRowmapper slotDetailRowmapper;
	
	@Autowired
	private DocumentDetailsRowMapper detailsRowMapper;
	@Autowired
	private JdbcTemplate jdbcTemplate;
	@Autowired
	private CommunityHallSlotAvailabilityRowMapper availabilityRowMapper;
	@Autowired
	private UserDetailMapper userDetailRowMapper;
	
	public static final String SELECT_NEXT_SEQUENCE = "select nextval('seq_id_eg_chb_booking')";

	@Override
	public void saveCommunityHallBooking(CommunityHallBookingRequest bookingRequest) {
		log.info("Saving community hall booking request data for booking no : " + bookingRequest.getHallsBookingApplication().getBookingNo());
		producer.push(bookingConfiguration.getCommunityHallBookingSaveTopic(), bookingRequest);

	}
	
	public Long getNextSequence() {
		return jdbcTemplate.queryForObject(SELECT_NEXT_SEQUENCE, Long.class);
	}

	@Override
	public void saveCommunityHallBookingInit(CommunityHallBookingRequest bookingRequest) {
		log.info("Saving community hall booking init data : " + bookingRequest.getHallsBookingApplication().getBookingId());
		RequestInfo requestInfo = bookingRequest.getRequestInfo();
		CommunityHallBookingDetail bookingDetail = bookingRequest.getHallsBookingApplication();
		CommunityHallBookingRequestInit testPersist = CommunityHallBookingRequestInit.builder()
				.bookingId(bookingDetail.getBookingId()).tenantId(bookingDetail.getTenantId())
				.bookingStatus(bookingDetail.getBookingStatus())
				.bookingDetails(bookingRequest.getHallsBookingApplication()).createdBy(requestInfo.getUserInfo().getUuid())
				.createdDate(CommunityHallBookingUtil.getCurrentTimestamp()).lastModifiedBy(requestInfo.getUserInfo().getUuid())
				.lastModifiedDate(CommunityHallBookingUtil.getCurrentTimestamp()).build();
		CommunityHallBookingInitDetail bookingPersiter = CommunityHallBookingInitDetail.builder()
				.hallsBookingApplication(testPersist).build();
		producer.push(bookingConfiguration.getCommunityHallBookingInitSaveTopic(), bookingPersiter);

	}

	@Override
	public List<CommunityHallBookingDetail> getBookingDetails(
			CommunityHallBookingSearchCriteria bookingSearchCriteria) {
		List<Object> preparedStmtList = new ArrayList<>();
		String query = queryBuilder.getCommunityHallBookingSearchQuery(bookingSearchCriteria, preparedStmtList);

		log.info("getBookingDetails : Final query: " + query );
		log.info("preparedStmtList :  " + preparedStmtList);
		List<CommunityHallBookingDetail> bookingDetails = jdbcTemplate.query(query, preparedStmtList.toArray(),
				bookingRowmapper);
		
		log.info("Fetched booking details size : " + bookingDetails.size());
		
		if(bookingDetails.size() == 0) {
			return bookingDetails; 
		}
		
		HashMap<String , CommunityHallBookingDetail> bookingMap =  bookingDetails.stream().collect(Collectors.toMap(CommunityHallBookingDetail::getBookingId,
	           Function.identity(),
	            (left, right) -> left,
	            HashMap::new));
		
		List<String> bookingIds = new ArrayList<String>();
		bookingIds.addAll(bookingMap.keySet());
		
		List<BookingSlotDetail> slotDetails = jdbcTemplate.
				query(queryBuilder.getSlotDetailsQuery(bookingIds), bookingIds.toArray(), slotDetailRowmapper);
		slotDetails.stream().forEach(slotDetail -> {
			bookingMap.get(slotDetail.getBookingId()).addBookingSlots(slotDetail);
		});
		
		List<DocumentDetail> documentDetails = jdbcTemplate.query(queryBuilder.getDocumentDetailsQuery(bookingIds), bookingIds.toArray(),
				detailsRowMapper);
		
		documentDetails.stream().forEach(documentDetail -> {
			bookingMap.get(documentDetail.getBookingId()).addUploadedDocumentDetailsItem(documentDetail);
		});
		return bookingDetails;
	}

	@Override
	public void updateBooking(@Valid CommunityHallBookingRequest communityHallsBookingRequest) {
		log.info("Updating community hall booking request data for booking no : " + communityHallsBookingRequest.getHallsBookingApplication().getBookingNo());
		producer.push(bookingConfiguration.getCommunityHallBookingUpdateTopic(), communityHallsBookingRequest);
	}

	@Override
	public List<CommunityHallSlotAvailabilityDetail> getCommunityHallSlotAvailability(
			CommunityHallSlotSearchCriteria criteria) {
		List<Object> paramsList = new ArrayList<>();
		
		StringBuilder query = queryBuilder.getCommunityHallSlotAvailabilityQuery(criteria, paramsList);
		
		String hallCodeQuery = " AND ecsd.hall_code ";
		
		if(StringUtils.isNotBlank(criteria.getHallCode())) {
			query.append(hallCodeQuery).append(" = ? ");
			paramsList.add(criteria.getHallCode());
		}else {
			List<String> hallCodes = criteria.getHallCodes();
			query.append(hallCodeQuery).append(" IN ( ");
			int i = 0;
			while(i < hallCodes.size()) {
				query.append(" ? ");
				if(i != hallCodes.size() - 1) {
					query.append( " , ");
				}
				
				paramsList.add(hallCodes.get(i));
				
				i++;
			}
			query.append(" ) "); 
		}

		log.info("getBookingDetails : Final query: " + query);
		log.info("paramsList : " + paramsList);
		List<CommunityHallSlotAvailabilityDetail> availabiltityDetails = jdbcTemplate.query(query.toString(), paramsList.toArray(),
				availabilityRowMapper);
		
		log.info("Fetched slot availabilty details : " + availabiltityDetails);
		return availabiltityDetails;
	}

	public List<CommunityHallSlotAvailabilityDetail> getBookingCodeSlots(String code) {
		StringBuilder query = queryBuilder.getBookingCodeSlotsQuery(code);
		List<Object> paramsList = new ArrayList<>();
		paramsList.add(code);
		List<CommunityHallSlotAvailabilityDetail> availabiltityDetails = jdbcTemplate.query(query.toString(), paramsList.toArray(),
				availabilityRowMapper);
		return availabiltityDetails;
	}
	
	@Override
	public List<java.util.Map<String, Object>> getApprovedSlotsOfHall(String tenantId, String communityHallCode,
			String hallCode, String excludeBookingId) {
		return jdbcTemplate.queryForList(queryBuilder.APPROVED_SLOTS_OF_HALL_QUERY, tenantId, communityHallCode,
				hallCode, excludeBookingId);
	}

	@Override
	public List<java.util.Map<String, Object>> getActiveSlotsOfHall(String tenantId, String communityHallCode,
			String hallCode, String excludeBookingId) {
		return jdbcTemplate.queryForList(CommunityHallBookingQueryBuilder.ACTIVE_SLOTS_OF_HALL_QUERY, tenantId,
				communityHallCode, hallCode, excludeBookingId);
	}

	@Override
	public void lockApprovedDates(String tenantId, String communityHallCode, String hallCode, String bookingNo,
			java.util.Collection<java.time.LocalDate> days) {
		String csv = days.stream().map(java.time.LocalDate::toString).collect(java.util.stream.Collectors.joining(","));
		jdbcTemplate.update(CommunityHallBookingQueryBuilder.LOCK_APPROVED_DATES_QUERY, tenantId, communityHallCode,
				hallCode, bookingNo, System.currentTimeMillis(), csv);
	}

	@Override
	public void releaseApprovedDates(String bookingNo) {
		jdbcTemplate.update("DELETE FROM eg_chb_approved_slot_lock WHERE booking_no = ?", bookingNo);
	}

	@Override
	public String getApprovedDateHolder(String tenantId, String communityHallCode, String hallCode,
			java.time.LocalDate day) {
		List<String> holders = jdbcTemplate.queryForList("SELECT booking_no FROM eg_chb_approved_slot_lock "
				+ "WHERE tenant_id = ? AND community_hall_code = ? AND hall_code = ? AND booking_date = ?",
				String.class, tenantId, communityHallCode, hallCode, java.sql.Date.valueOf(day));
		return holders.isEmpty() ? null : holders.get(0);
	}

	@Override
	public String getApproverName(String UlbName) {
		StringBuilder query = queryBuilder.getApproverNameQuery(UlbName);
		List<Object> paramsList = new ArrayList<>();
		paramsList.add(UlbName);
		log.info("query for usename " + UlbName + "  " + query.toString());
		return  jdbcTemplate.queryForObject(query.toString(), String.class,UlbName);

//		User user = jdbcTemplate.query(query.toString(), paramsList.toArray(),userDetailRowMapper);
//		return user;
	}
	
	@Override
	public void updateSlotStatusToAvailable(CommunityHallBookingRequest bookingRequest) {
	    List<String> bookingIds = new ArrayList<>();
	    bookingIds.add(bookingRequest.getHallsBookingApplication().getBookingId());
	    List<BookingSlotDetail> slotDetails = jdbcTemplate.query(
	            queryBuilder.getSlotDetailsQuery(bookingIds),
	            bookingIds.toArray(),
	            slotDetailRowmapper
	    );
	    slotDetails.forEach(slotDetail -> {
	        slotDetail.setStatus("AVAILABLE");
	     });
	    bookingRequest.getHallsBookingApplication().setBookingSlotDetails(slotDetails);
		//producer.push(bookingConfiguration.getCommunityHallBookingUpdateTopic(), bookingRequest);
//return '';

	  }
}
