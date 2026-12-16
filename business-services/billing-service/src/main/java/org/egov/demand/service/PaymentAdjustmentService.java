package org.egov.demand.service;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.egov.common.contract.request.RequestInfo;
import org.egov.demand.model.AuditDetails;
import org.egov.demand.model.BillV2.BillStatus;
import org.egov.demand.model.Demand;
import org.egov.demand.model.DemandCriteria;
import org.egov.demand.model.DemandDetail;
import org.egov.demand.model.UpdateBillCriteria;
import org.egov.demand.paymentadjustment.model.PaymentAdjustment;
import org.egov.demand.paymentadjustment.model.PaymentAdjustmentRequest;
import org.egov.demand.repository.BillRepositoryV2;
import org.egov.demand.repository.PaymentAdjustmentRepository;
import org.egov.demand.util.Util;
import org.egov.demand.web.contract.DemandRequest;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

/**
 * Handles manual correction of a consumer's outstanding demand to credit:
 * - a payment collected twice against the same consumer,
 * - a payment collected against the wrong consumer code,
 * - a balance carried forward from a previous (non-DIGIT) portal,
 * against the correct consumer's current demand.
 *
 * This is a lightweight, direct entry (no workflow, no GL/voucher impact) -
 * it only reduces the due amount shown on the target demand/bill. Reversing
 * the original wrong/duplicate payment, if any, is expected to be done
 * separately via the existing payment-cancellation flow in collection-service.
 */
@Service
public class PaymentAdjustmentService {

	@Autowired
	private DemandService demandService;

	@Autowired
	private BillRepositoryV2 billRepositoryV2;

	@Autowired
	private PaymentAdjustmentRepository paymentAdjustmentRepository;

	@Autowired
	private Util util;

	private static final String SOURCETYPE_LEGACY_PORTAL = "LEGACY_PORTAL";

	/**
	 * businessService -> the ADVANCE_COLLECTION taxhead used to carry the
	 * adjustment as a reduction on the target demand.
	 */
	private static final Map<String, String> ADVANCE_TAXHEAD_BY_BUSINESSSERVICE = new HashMap<>();
	static {
		ADVANCE_TAXHEAD_BY_BUSINESSSERVICE.put("PT", "PT_ADVANCE_CARRYFORWARD");
		ADVANCE_TAXHEAD_BY_BUSINESSSERVICE.put("GB", "GB_ADVANCE_CARRYFORWARD");
	}

	public PaymentAdjustment create(PaymentAdjustmentRequest paymentAdjustmentRequest) {

		PaymentAdjustment adjustment = paymentAdjustmentRequest.getPaymentAdjustment();
		RequestInfo requestInfo = paymentAdjustmentRequest.getRequestInfo();

		validate(adjustment);

		String taxHeadMasterCode = ADVANCE_TAXHEAD_BY_BUSINESSSERVICE.get(adjustment.getBusinessService());

		DemandCriteria demandCriteria = DemandCriteria.builder()
				.tenantId(adjustment.getTenantId())
				.businessService(adjustment.getBusinessService())
				.consumerCode(Collections.singleton(adjustment.getConsumerCode()))
				.isPaymentCompleted(false)
				.build();

		List<Demand> demands = demandService.getDemands(demandCriteria, requestInfo);

		if (CollectionUtils.isEmpty(demands)) {

			if (SOURCETYPE_LEGACY_PORTAL.equals(adjustment.getSourceType()))
				return createPendingAdjustment(adjustment, requestInfo, taxHeadMasterCode);

			throw new CustomException("EG_BS_PAYMENTADJUSTMENT_NO_DEMAND_ERROR",
					"No outstanding demand found for consumerCode: " + adjustment.getConsumerCode()
							+ " and businessService: " + adjustment.getBusinessService()
							+ ", a payment adjustment cannot be applied without an outstanding demand");
		}

		if (demands.size() > 1)
			Collections.sort(demands, Comparator.comparing(Demand::getTaxPeriodFrom)
					.thenComparing(Demand::getTaxPeriodTo).reversed());

		Demand demand = demands.get(0);

		AuditDetails auditDetails = util.getAuditDetail(requestInfo);

		Map<String, Object> additionalDetails = new LinkedHashMap<>();
		additionalDetails.put("reason", adjustment.getReason());
		additionalDetails.put("sourceType", adjustment.getSourceType());
		additionalDetails.put("sourceReference", adjustment.getSourceReference());
		additionalDetails.put("adjustedBy", auditDetails.getCreatedBy());
		additionalDetails.put("adjustedTime", auditDetails.getCreatedTime());

		DemandDetail demandDetail = DemandDetail.builder()
				.id(UUID.randomUUID().toString())
				.demandId(demand.getId())
				.tenantId(demand.getTenantId())
				.taxHeadMasterCode(taxHeadMasterCode)
				.taxAmount(adjustment.getAmount().negate())
				.collectionAmount(BigDecimal.ZERO)
				.additionalDetails(additionalDetails)
				.auditDetails(auditDetails)
				.build();

		demand.getDemandDetails().add(demandDetail);

		demandService.update(new DemandRequest(requestInfo, Arrays.asList(demand)), null);

		billRepositoryV2.updateBillStatus(UpdateBillCriteria.builder()
				.statusToBeUpdated(BillStatus.EXPIRED)
				.businessService(adjustment.getBusinessService())
				.consumerCodes(Collections.singleton(adjustment.getConsumerCode()))
				.tenantId(adjustment.getTenantId())
				.build());

		adjustment.setId(UUID.randomUUID().toString());
		adjustment.setDemandId(demand.getId());
		adjustment.setTaxHeadMasterCode(taxHeadMasterCode);
		adjustment.setStatus("APPLIED");
		adjustment.setAuditDetails(auditDetails);

		return adjustment;
	}

	/**
	 * Raised against a consumerCode with no open demand yet - typically a
	 * legacy-portal balance identified before the first bill is generated in
	 * the new system. Persisted as PENDING; it is consumed automatically as a
	 * credit line on the next demand created for this consumerCode (see
	 * {@code DemandService.create}).
	 */
	private PaymentAdjustment createPendingAdjustment(PaymentAdjustment adjustment, RequestInfo requestInfo,
			String taxHeadMasterCode) {

		AuditDetails auditDetails = util.getAuditDetail(requestInfo);

		adjustment.setId(UUID.randomUUID().toString());
		adjustment.setTaxHeadMasterCode(taxHeadMasterCode);
		adjustment.setStatus("PENDING");
		adjustment.setAuditDetails(auditDetails);

		paymentAdjustmentRepository.savePendingAdjustment(adjustment);

		return adjustment;
	}

	private void validate(PaymentAdjustment adjustment) {

		Map<String, String> errorMap = new HashMap<>();

		if (!ADVANCE_TAXHEAD_BY_BUSINESSSERVICE.containsKey(adjustment.getBusinessService()))
			errorMap.put("EG_BS_PAYMENTADJUSTMENT_BUSINESSSERVICE_ERROR",
					"Payment adjustment is only supported for businessService in : "
							+ ADVANCE_TAXHEAD_BY_BUSINESSSERVICE.keySet());

		if (adjustment.getAmount() == null || adjustment.getAmount().compareTo(BigDecimal.ZERO) <= 0)
			errorMap.put("EG_BS_PAYMENTADJUSTMENT_AMOUNT_ERROR", "amount must be greater than zero");

		if (!CollectionUtils.isEmpty(errorMap))
			throw new CustomException(errorMap);
	}
}
