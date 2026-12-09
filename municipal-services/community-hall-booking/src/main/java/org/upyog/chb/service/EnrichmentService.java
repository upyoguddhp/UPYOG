package org.upyog.chb.service;

import java.util.List;
import java.util.stream.Collectors;

import org.apache.commons.lang.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.upyog.chb.config.CommunityHallBookingConfiguration;
import org.upyog.chb.constants.CommunityHallBookingConstants;
import org.upyog.chb.enums.BookingStatusEnum;
import org.upyog.chb.repository.IdGenRepository;
import org.upyog.chb.repository.impl.CommunityHallBookingRepositoryImpl;
import org.upyog.chb.util.CommunityHallBookingUtil;
import org.upyog.chb.web.models.AuditDetails;
import org.upyog.chb.web.models.CommunityHallBookingDetail;
import org.upyog.chb.web.models.CommunityHallBookingRequest;
import org.upyog.chb.web.models.idgen.IdResponse;

import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class EnrichmentService {

	@Autowired
	private CommunityHallBookingConfiguration config;

	@Autowired
	private IdGenRepository idGenRepository;

	@Autowired
	private CommunityHallBookingRepositoryImpl communityHallBookingRepositoryImpl;
	
	public void enrichCreateBookingRequest(CommunityHallBookingRequest bookingRequest) {
		 String bookingId = CommunityHallBookingUtil.getRandonUUID();
		CommunityHallBookingDetail bookingDetail = bookingRequest.getHallsBookingApplication();
		RequestInfo requestInfo = bookingRequest.getRequestInfo();
		AuditDetails auditDetails = CommunityHallBookingUtil.getAuditDetails(requestInfo.getUserInfo().getUuid(), true);
		
		Long seq=communityHallBookingRepositoryImpl.getNextSequence();
		bookingDetail.setAuditDetails(auditDetails);
		bookingDetail.setBookingId(bookingId);
		bookingDetail.setBookingRefNo(getApplicationNo(seq));
		bookingDetail.setBookingNo(getApplicationNo(seq));
		bookingDetail.setApplicationDate(auditDetails.getCreatedTime());
		bookingDetail.setBookingStatus(BookingStatusEnum.valueOf(bookingDetail.getBookingStatus()).toString());

		// Updating id and status for slot details
		bookingDetail.getBookingSlotDetails().stream().forEach(slot -> {
			slot.setBookingId(bookingId);
			slot.setSlotId(CommunityHallBookingUtil.getRandonUUID());
			// Check Slot staus before setting TODO: booking_created
			slot.setStatus(BookingStatusEnum.valueOf(slot.getStatus()).toString());
			slot.setAuditDetails(auditDetails);
		});

		// Updating id booking in documents
		/*
		 * bookingDetail.getUploadedDocumentDetails().stream().forEach(document -> {
		 * document.setBookingId(bookingId);
		 * document.setDocumentDetailId(CommunityHallBookingUtil.getRandonUUID());
		 * document.setAuditDetails(auditDetails); });
		 */

		bookingDetail.getApplicantDetail().setBookingId(bookingId);
		bookingDetail.getApplicantDetail().setApplicantDetailId(CommunityHallBookingUtil.getRandonUUID());
		bookingDetail.getApplicantDetail().setAuditDetails(auditDetails);

		bookingDetail.getAddress().setAddressId(CommunityHallBookingUtil.getRandonUUID());
		bookingDetail.getAddress().setApplicantDetailId(bookingDetail.getApplicantDetail().getApplicantDetailId());

		List<String> customIds = getIdList(requestInfo, bookingDetail.getTenantId(),
				config.getCommunityHallBookingIdKey(), config.getCommunityHallBookingIdFromat(), 1);

		log.info("Enriched booking request for booking no :" + customIds.get(0));

		//bookingDetail.setBookingNo(customIds.get(0));
	
		

	}

	public String getApplicationNo(Long seq) {
	    String template = "BK-000-[SEQ]";
	    template = template.replace("[SEQ]", String.valueOf(seq));
	    // template = template.replace("[ULBNAME]", String.valueOf(ub));
	    return template;
	}
	  
	/**
	 * Returns a list of numbers generated from idgen
	 *
	 * @param requestInfo RequestInfo from the request
	 * @param tenantId    tenantId of the city
	 * @param idKey       code of the field defined in application properties for
	 *                    which ids are generated for
	 * @param idformat    format in which ids are to be generated
	 * @param count       Number of ids to be generated
	 * @return List of ids generated using idGen service
	 */
	private List<String> getIdList(RequestInfo requestInfo, String tenantId, String idKey, String idformat, int count) {
		List<IdResponse> idResponses = idGenRepository.getId(requestInfo, tenantId, idKey, idformat, count)
				.getIdResponses();

		if (CollectionUtils.isEmpty(idResponses))
			throw new CustomException("IDGEN ERROR", "No ids returned from idgen Service");

		return idResponses.stream().map(IdResponse::getId).collect(Collectors.toList());
	}

	/**
	 * True for a workflow step that is neither the approval nor a closing action. A request without a
	 * workflow (payment confirmation) is not a workflow step.
	 */
	private static boolean isIntermediateWorkflowAction(org.upyog.chb.web.models.workflow.ProcessInstance workflow) {
		if (workflow == null || StringUtils.isBlank(workflow.getAction())) {
			return false;
		}
		String action = workflow.getAction();
		return !(StringUtils.equalsIgnoreCase(CommunityHallBookingConstants.ACTION_APPROVE, action)
				|| StringUtils.equalsIgnoreCase(CommunityHallBookingConstants.ACTION_REJECT, action)
				|| StringUtils.equalsIgnoreCase(CommunityHallBookingConstants.ACTION_CANCEL, action));
	}

	public void enrichUpdateBookingRequest(CommunityHallBookingRequest communityHallsBookingRequest,
			BookingStatusEnum statusEnum) {
		AuditDetails auditDetails = CommunityHallBookingUtil
				.getAuditDetails(communityHallsBookingRequest.getRequestInfo().getUserInfo().getUuid(), false);
		CommunityHallBookingDetail bookingDetail = communityHallsBookingRequest.getHallsBookingApplication();
		// forward, verify and similar steps keep the booking status and slot statuses as they are
		boolean intermediate = statusEnum != null && isIntermediateWorkflowAction(bookingDetail.getWorkflow());
		if (statusEnum != null && !intermediate) {

			bookingDetail.setBookingStatus(statusEnum.toString());
			// bookingDetail.setReceiptNo(paymentRequest.getPayment().getTransactionNumber());;

			if (StringUtils.equalsIgnoreCase(CommunityHallBookingConstants.ACTION_REJECT,
					communityHallsBookingRequest.getHallsBookingApplication().getWorkflow().getAction())) {

				bookingDetail.getBookingSlotDetails().stream().forEach(slot -> {
					slot.setStatus("AVAILABLE");
				});

			} else if(StringUtils.equalsIgnoreCase(CommunityHallBookingConstants.ACTION_CANCEL,
					communityHallsBookingRequest.getHallsBookingApplication().getWorkflow().getAction())) {
				 {
					bookingDetail.getBookingSlotDetails().stream().forEach(slot -> {
						slot.setStatus("AVAILABLE");
					});

				}
				
			} else {
				bookingDetail.getBookingSlotDetails().stream().forEach(slot -> {
					slot.setStatus(statusEnum.toString());
				});
			}
		}

		communityHallsBookingRequest.getHallsBookingApplication().setPaymentDate(auditDetails.getLastModifiedTime());
		communityHallsBookingRequest.getHallsBookingApplication().setAuditDetails(auditDetails);

	}

}
