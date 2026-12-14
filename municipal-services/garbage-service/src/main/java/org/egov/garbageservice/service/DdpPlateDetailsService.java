package org.egov.garbageservice.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.egov.common.contract.request.RequestInfo;
import org.egov.garbageservice.model.DdpPlateDetail;
import org.egov.garbageservice.model.DdpPlateDetailsRequest;
import org.egov.garbageservice.model.DdpPlateDetailsResponse;
import org.egov.garbageservice.model.DdpPlateRaw;
import org.egov.garbageservice.model.PtAddress;
import org.egov.garbageservice.model.PtOwnerInfo;
import org.egov.garbageservice.model.PtProperty;
import org.egov.garbageservice.model.PtPropertyResponse;
import org.egov.garbageservice.repository.DdpPlateRepository;
import org.egov.garbageservice.util.GrbgConstants;
import org.egov.garbageservice.util.ResponseInfoFactory;
import org.egov.garbageservice.util.RestCallRepository;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Digital door plate details for a citizen's own garbage accounts, enriched
 * from property-services (owner name/mobile, ward, address) rather than the
 * garbage account's own copies of those fields.
 */
@Service
public class DdpPlateDetailsService {

	@Autowired
	private DdpPlateRepository ddpPlateRepository;

	@Autowired
	private ResponseInfoFactory responseInfoFactory;

	@Autowired
	private RestCallRepository restCallRepository;

	@Autowired
	private GrbgConstants grbgConstants;

	@Autowired
	private ObjectMapper objectMapper;

	public DdpPlateDetailsResponse search(DdpPlateDetailsRequest request) {
		if (null == request) {
			throw new CustomException("INVALID_REQUEST", "Request body is mandatory.");
		}
		RequestInfo requestInfo = request.getRequestInfo();
		if (null == requestInfo || null == requestInfo.getUserInfo()
				|| !StringUtils.hasText(requestInfo.getUserInfo().getUuid())) {
			throw new CustomException("INVALID_REQUEST", "UserInfo is missing in the RequestInfo.");
		}

		List<DdpPlateRaw> rawPlates = ddpPlateRepository.findByUserUuid(requestInfo.getUserInfo().getUuid(),
				request.getTenantId());

		return DdpPlateDetailsResponse.builder()
				.responseInfo(responseInfoFactory.createResponseInfoFromRequestInfo(requestInfo, true))
				.plates(toDetails(rawPlates, requestInfo)).build();
	}

	/**
	 * Properties are fetched per tenant, since property-services' search is
	 * tenant-scoped and a citizen's garbage accounts can span more than one
	 * ULB.
	 */
	private List<DdpPlateDetail> toDetails(List<DdpPlateRaw> rawPlates, RequestInfo requestInfo) {
		if (CollectionUtils.isEmpty(rawPlates)) {
			return Collections.emptyList();
		}

		Map<String, List<DdpPlateRaw>> rawPlatesByTenant = rawPlates.stream()
				.filter(raw -> StringUtils.hasText(raw.getTenantId()))
				.collect(Collectors.groupingBy(DdpPlateRaw::getTenantId));

		Map<String, PtProperty> propertyBySystemPropertyId = new HashMap<>();
		rawPlatesByTenant.forEach((tenantId, plates) -> {
			List<String> systemPropertyIds = plates.stream().map(DdpPlateRaw::getSystemPropertyId)
					.filter(StringUtils::hasText).distinct().collect(Collectors.toList());
			propertyBySystemPropertyId.putAll(fetchPropertiesBySystemPropertyId(requestInfo, tenantId, systemPropertyIds));
		});

		List<DdpPlateDetail> details = new ArrayList<>();
		for (DdpPlateRaw raw : rawPlates) {
			PtProperty property = StringUtils.hasText(raw.getSystemPropertyId())
					? propertyBySystemPropertyId.get(raw.getSystemPropertyId())
					: null;
			PtOwnerInfo owner = null == property ? null : findPrimaryOwner(property.getOwners());
			PtAddress address = null == property ? null : property.getAddress();

			details.add(DdpPlateDetail.builder().garbageId(raw.getApplicationNo())
					.ulb(raw.getUlb())
					.propertyId(null != property && StringUtils.hasText(property.getPropertyId())
							? property.getPropertyId()
							: raw.getPropertyId())
					.ownerName(null == owner ? null : owner.getPropertyOwnerName())
					.mobileNumber(null == owner ? null : owner.getMobileNumber())
					.ward(toWard(address))
					.address(toPropertyAddress(address))
					.build());
		}
		return details;
	}

	private PtOwnerInfo findPrimaryOwner(List<PtOwnerInfo> owners) {
		if (CollectionUtils.isEmpty(owners)) {
			return null;
		}
		return owners.stream().filter(owner -> Boolean.TRUE.equals(owner.getIsPrimaryOwner())).findFirst()
				.orElse(owners.get(0));
	}

	/**
	 * Reads the display address from eg_pt_address's additionalDetails ->
	 * propertyAddress key (populated by property-services itself), rather
	 * than reconstructing one from doorNo/street/city - same convention as
	 * {@code GarbageAccountService.toPropertyAddress}.
	 */
	private String toPropertyAddress(PtAddress address) {
		if (null == address || null == address.getAdditionalDetails()) {
			return null;
		}
		JsonNode propertyAddress = address.getAdditionalDetails().path("propertyAddress");
		return propertyAddress.isMissingNode() || propertyAddress.isNull() ? null : propertyAddress.asText();
	}

	/** Reads the display ward from the same additionalDetails -> wardNumber key DdpDispatchService's scanned-plate list uses. */
	private String toWard(PtAddress address) {
		if (null == address || null == address.getAdditionalDetails()) {
			return null;
		}
		return address.getAdditionalDetails().path("wardNumber").asText(null);
	}

	/**
	 * Batch-fetches property-services Property records for the given
	 * systemPropertyIds (50 per call, matching property-services' own search
	 * convention), keyed by propertyId for lookup - same mechanism as
	 * {@code DdpDispatchService.fetchPropertiesBySystemPropertyId}, kept
	 * separate here so this feature doesn't depend on that class.
	 */
	private Map<String, PtProperty> fetchPropertiesBySystemPropertyId(RequestInfo requestInfo, String tenantId,
			List<String> systemPropertyIds) {
		if (CollectionUtils.isEmpty(systemPropertyIds) || !StringUtils.hasText(tenantId)) {
			return Collections.emptyMap();
		}

		Map<String, PtProperty> propertyMap = new HashMap<>();
		int batchSize = 50;

		for (int i = 0; i < systemPropertyIds.size(); i += batchSize) {
			List<String> batch = systemPropertyIds.subList(i, Math.min(i + batchSize, systemPropertyIds.size()));

			StringBuilder uri = new StringBuilder(grbgConstants.getPropertyServiceHostUrl())
					.append(grbgConstants.getPropertySearchEndpoint()).append("?tenantId=").append(tenantId)
					.append("&propertyIds=").append(String.join(",", batch));

			Map<String, Object> requestBody = new HashMap<>();
			requestBody.put("RequestInfo", requestInfo);

			Object response = restCallRepository.fetchResult(uri, requestBody);
			if (null == response) {
				continue;
			}

			PtPropertyResponse propertyResponse = objectMapper.convertValue(response, PtPropertyResponse.class);
			if (null != propertyResponse && !CollectionUtils.isEmpty(propertyResponse.getProperties())) {
				propertyResponse.getProperties().forEach(property -> {
					if (StringUtils.hasText(property.getPropertyId())) {
						propertyMap.put(property.getPropertyId(), property);
					}
				});
			}
		}

		return propertyMap;
	}
}
