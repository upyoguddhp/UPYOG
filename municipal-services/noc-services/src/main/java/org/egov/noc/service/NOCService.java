package org.egov.noc.service;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.noc.config.NOCConfiguration;
import org.egov.noc.repository.NOCRepository;
import org.egov.noc.repository.ServiceRequestRepository;
import org.egov.noc.util.NOCConstants;
import org.egov.noc.util.NOCUtil;
import org.egov.noc.validator.NOCValidator;
import org.egov.noc.web.model.DMSResponse;
import org.egov.noc.web.model.DmsRequest;
import org.egov.noc.web.model.Noc;
import org.egov.noc.web.model.NocRequest;
import org.egov.noc.web.model.NocSearchCriteria;
import org.egov.noc.web.model.PDFRequest;
import org.egov.noc.web.model.RequestInfoWrapper;
import org.egov.noc.web.model.workflow.BusinessService;
import org.egov.noc.web.model.workflow.ProcessInstanceResponse;
import org.egov.noc.workflow.WorkflowIntegrator;
import org.egov.noc.workflow.WorkflowService;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.IOException;
import org.apache.commons.io.FileUtils;

import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class NOCService {
	
	@Autowired
	private NOCValidator nocValidator;
	
	@Autowired
	private WorkflowIntegrator wfIntegrator;
	
	@Autowired
	private NOCUtil nocUtil;
	
	@Autowired
	private NOCRepository nocRepository;
	
	@Autowired
	private EnrichmentService enrichmentService;
	
	@Autowired
	private WorkflowService workflowService;
	
	@Autowired
	private NOCConfiguration config;

	@Autowired
	private ServiceRequestRepository serviceRequestRepository;

	@Autowired
	private ObjectMapper mapper;
	
	@Autowired
	private NOCBillingService nocBillingService;
	
	@Autowired
	private ReportService reportService;
	
	@Autowired
	private AlfrescoService alfrescoService;
	
	@Autowired
	private NOCService nocService;

	/**
	 * entry point from controller, takes care of next level logic from controller to create NOC application
	 * @param nocRequest
	 * @return
	 */
	public List<Noc> create(NocRequest nocRequest) {
		String tenantId = nocRequest.getNoc().getTenantId().split("\\.")[0];
		Object mdmsData = nocUtil.mDMSCall(nocRequest.getRequestInfo(), tenantId);
		Map<String, String> additionalDetails = nocValidator.getOrValidateBussinessService(nocRequest.getNoc(), mdmsData);
		nocValidator.validateCreate(nocRequest,  mdmsData);
		enrichmentService.enrichCreateRequest(nocRequest, mdmsData);
		if(!ObjectUtils.isEmpty(nocRequest.getNoc().getWorkflow()) && !StringUtils.isEmpty(nocRequest.getNoc().getWorkflow().getAction())) {
		  wfIntegrator.callWorkFlow(nocRequest, additionalDetails.get(NOCConstants.WORKFLOWCODE));
		}else{
		  nocRequest.getNoc().setApplicationStatus(NOCConstants.CREATED_STATUS);
		}
		nocRepository.save(nocRequest);
		return Arrays.asList(nocRequest.getNoc());
	}
	/**
	 * entry point from controller, takes care of next level logic from controller to update NOC application
	 * @param nocRequest
	 * @return
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	public List<Noc> update(NocRequest nocRequest) {
		String tenantId = nocRequest.getNoc().getTenantId().split("\\.")[0];
		Object mdmsData = nocUtil.mDMSCall(nocRequest.getRequestInfo(), tenantId);
		Map<String, String> additionalDetails  ;
		if(!ObjectUtils.isEmpty(nocRequest.getNoc().getAdditionalDetails()))  {
			additionalDetails = (Map) nocRequest.getNoc().getAdditionalDetails();
		} else {
			additionalDetails = nocValidator.getOrValidateBussinessService(nocRequest.getNoc(), mdmsData);
		}
		Noc searchResult = getNocForUpdate(nocRequest);
	    log.info("Application status in DB: {}", searchResult.getApplicationStatus());
		if(searchResult.getApplicationStatus().equalsIgnoreCase("AUTO_APPROVED")
				&& nocRequest.getNoc().getApplicationStatus().equalsIgnoreCase("INPROGRESS"))
		{
			log.info("NOC_UPDATE_ERROR_AUTO_APPROVED_TO_INPROGRESS_NOTALLOWED");
			throw new CustomException("AutoApproveException","NOC_UPDATE_ERROR_AUTO_APPROVED_TO_INPROGRESS_NOTALLOWED");
		}
		nocValidator.validateUpdate(nocRequest, searchResult, additionalDetails.get(NOCConstants.MODE), mdmsData);
		enrichmentService.enrichNocUpdateRequest(nocRequest, searchResult);
		
		if(!ObjectUtils.isEmpty(nocRequest.getNoc().getWorkflow())
				&& !StringUtils.isEmpty(nocRequest.getNoc().getWorkflow().getAction())) {
		   wfIntegrator.callWorkFlow(nocRequest, additionalDetails.get(NOCConstants.WORKFLOWCODE));
		   enrichmentService.postStatusEnrichment(nocRequest, additionalDetails.get(NOCConstants.WORKFLOWCODE));
		   
		   String action = nocRequest.getNoc().getWorkflow().getAction();
		    if ("RETURN_TO_INITIATOR_FOR_PAYMENT".equalsIgnoreCase(action)) {
		    	 nocBillingService.generateBill(nocRequest);
		    }
		    
		    if (NOCConstants.ACTION_APPROVE.equalsIgnoreCase(action)) {
		    	createAndUploadPDF(nocRequest);
		    }
		    
		   BusinessService businessService = workflowService.getBusinessService(nocRequest.getNoc(),
				   nocRequest.getRequestInfo(), additionalDetails.get(NOCConstants.WORKFLOWCODE));
		   if(businessService == null)
			   nocRepository.update(nocRequest, true);
		   else
			   nocRepository.update(nocRequest, workflowService.isStateUpdatable(nocRequest.getNoc().getApplicationStatus(), businessService));
		}else {
           nocRepository.update(nocRequest, Boolean.FALSE);
		}
		
		return Arrays.asList(nocRequest.getNoc());
	}

	
	public List<Noc> search(NocSearchCriteria criteria, RequestInfo requestInfo) {
		
		boolean isTenantScoped = criteria.getTenantId() != null;

		User user = requestInfo.getUserInfo();
		String userType = user.getType();
		List<String> roleCodes = user.getRoles().stream().map(Role::getCode).collect(Collectors.toList());

		if ("CITIZEN".equalsIgnoreCase(userType)) {
			criteria.setAccountId(Collections.singletonList(user.getUuid()));
			if (isTenantScoped) {
				criteria.setStatus(null);
			}
		} else if ("EMPLOYEE".equalsIgnoreCase(userType)) {
			if (isTenantScoped) {
				boolean hasTenantAccess = user.getRoles().stream()
						.anyMatch(role -> criteria.getTenantId().equals(role.getTenantId()));

				if (!hasTenantAccess) {
					throw new CustomException("UNAUTHORIZED", "Employee not authorized for this tenant");
				}
			}
		} else {
			throw new CustomException("UNAUTHORIZED", "User not authorized to search NOCs");
		}
		List<Noc> nocs = nocRepository.getNocData(criteria);
		if (CollectionUtils.isEmpty(nocs)) {
			return Collections.emptyList();
		}
		RequestInfoWrapper requestInfoWrapper = RequestInfoWrapper.builder().requestInfo(requestInfo).build();
		for (Noc noc : nocs) {
			Map<String, Object> additionalDetails = new HashMap<>();
			if (noc.getAdditionalDetails() instanceof Map) {
				additionalDetails = (Map<String, Object>) noc.getAdditionalDetails();
			}
			StringBuilder url = new StringBuilder(config.getWfHost()).append(config.getWfProcessPath())
					.append("?businessIds=").append(noc.getApplicationNo()).append("&tenantId=")
					.append(noc.getTenantId());
			Object result = serviceRequestRepository.fetchResult(url, requestInfoWrapper);
			ProcessInstanceResponse response;
			try {
				response = mapper.convertValue(result, ProcessInstanceResponse.class);
			} catch (IllegalArgumentException e) {
				throw new CustomException(NOCConstants.PARSING_ERROR, "Failed to parse workflow response");
			}
			if (response.getProcessInstances() != null && !response.getProcessInstances().isEmpty()
					&& response.getProcessInstances().get(0).getAssignee() != null) {
				additionalDetails.put("currentOwner", response.getProcessInstances().get(0).getAssignee().getName());
			} else {
				additionalDetails.put("currentOwner", null);
			}
			noc.setAdditionalDetails(additionalDetails);
		}
		return nocs;
	}

	/**
	 * Fetch the noc based on the id to update the NOC record
	 * @param nocRequest
	 * @return
	 */
	public Noc getNocForUpdate(NocRequest nocRequest) {		
		List<String> ids = Arrays.asList(nocRequest.getNoc().getId());
		NocSearchCriteria criteria = new NocSearchCriteria();
		criteria.setIds(ids);
		criteria.setTenantId(nocRequest.getNoc().getTenantId());
		List<Noc> nocList = search(criteria, nocRequest.getRequestInfo());
		if (CollectionUtils.isEmpty(nocList) ) {
			StringBuilder builder = new StringBuilder();
			builder.append("Noc Application not found for: ").append(nocRequest.getNoc().getId()).append(" :ID");
			throw new CustomException("INVALID_NOC_SEARCH", builder.toString());
		}else if( nocList.size() > 1) {
			StringBuilder builder = new StringBuilder();
			builder.append("Multiple Noc Application(s) not found for: ").append(nocRequest.getNoc().getId()).append(" :ID");
			throw new CustomException("INVALID_NOC_SEARCH", builder.toString());
		}
		return nocList.get(0);
	}
	
	/**
         * entry point from controller,applies the quired fileters and encrich search criteria and
         * return the noc application count the search criteria
         * @param nocRequest
         * @return
         */
        public Integer getNocCount(NocSearchCriteria criteria, RequestInfo requestInfo) {
                /*List<String> uuids = new ArrayList<String>();
                uuids.add(requestInfo.getUserInfo().getUuid());
                criteria.setAccountId(uuids);*/
                return nocRepository.getNocCount(criteria);
        }
	
		private String getMdmsCertificateTemplate(List<Noc> noc, RequestInfoWrapper requestInfoWrapper) {
			
		    Map<String, Object> mdmsCriteria = new HashMap<>();
			String[] tenantParts = noc.get(0).getTenantId().split("\\.");
			String uniqueIdentifier = noc.get(0).getNocType().replace("NOC", "_NOC");
			
			mdmsCriteria.put("tenantId", tenantParts[0]);
			mdmsCriteria.put("schemaCode", "NOC.CERTIFICATE");
			mdmsCriteria.put("uniqueIdentifiers",Collections.singletonList(uniqueIdentifier));
		
		    Map<String, Object> mdmsRequest = new HashMap<>();
		    mdmsRequest.put("RequestInfo", requestInfoWrapper.getRequestInfo());
		    mdmsRequest.put("MdmsCriteria", mdmsCriteria);
		
		    log.info("Fetching NOC certificate from MDMS for tenant {}", noc.get(0).getTenantId());
		
		    Object response = serviceRequestRepository.fetchResult(
		            new StringBuilder(config.getMdmsV2Host())
		                    .append(config.getMdmsV2SearchEndpoint()),
		            mdmsRequest
		    );
		
			Map<String, Object> responseMap = (Map<String, Object>) response;
			List<Map<String, Object>> mdmsList = (List<Map<String, Object>>) responseMap.get("mdms");
			Map<String, Object> mdmsData = (Map<String, Object>) mdmsList.get(0).get("data");
			String template = (String) mdmsData.get("data");
			
			return template;
		}
		
		public String generateNocTemplate(RequestInfoWrapper requestInfoWrapper,
				String applicationNo, String tenantid ) {
			NocSearchCriteria criteria = NocSearchCriteria.builder()
					.tenantId(tenantid)
					.applicationNo(applicationNo).build();
			
			List<Noc> nocList = nocService.search(criteria, requestInfoWrapper.getRequestInfo());
			if (nocList == null || nocList.isEmpty()) {
		        throw new CustomException("NOC_NOT_FOUND", "NOC application not found");
		    }
			String template = getMdmsCertificateTemplate(nocList, requestInfoWrapper);
			Noc noc = nocList.get(0);
			JsonNode propertyDetail = mapper.valueToTree(noc.getPropertyDetail());
			JsonNode citizenDetail = mapper.valueToTree(noc.getCitizenDetail());
			String certificateNo = noc.getNocNo() != null
		            ? noc.getNocNo() : noc.getApplicationNo();
			String issueDate = new SimpleDateFormat("dd/MM/yyyy").format(new Date());
		    String applicantName = citizenDetail.path("applicantName").asText("");
		    String address = propertyDetail.path("address").asText("");
		    String propertyId = propertyDetail.path("propertyId").asText("");
		    String garbageId = propertyDetail.path("garbageId").asText("");
		    String ulbName = propertyDetail.path("ulbName").asText("");
		    String ulbType = propertyDetail.path("ulbType").asText("");
		   
			LocalDate today = LocalDate.now();
			int year = today.getYear();
			String finYear = today.getMonthValue() >= 4 ? year + "-" + String.valueOf(year + 1).substring(2)
					: (year - 1) + "-" + String.valueOf(year).substring(2);
		    
		    template = template.replace("{{certificateNo}}", certificateNo);
		    template = template.replace("{{issueDate}}", issueDate);
		    template = template.replace("{{applicantName}}", applicantName);
		    template = template.replace("{{address}}", address);
		    template = template.replace("{{financialYear}}", finYear);
		    template = template.replace("{{propertyId}}", propertyId);
		    template = template.replace("{{garbageId}}", garbageId);
		    template = template.replace("{{ulbName}}", ulbName);
		    template = template.replace("{{ulbType}}", ulbType);

			return template;
		}
		
		private void createAndUploadPDF(NocRequest nocRequest) {
			 if (nocRequest.getNoc() != null && nocRequest.getNoc().getApplicationNo() != null) {
				 
				 PDFRequest pdfRequest = PDFRequest.builder()
					        .RequestInfo(nocRequest.getRequestInfo())
					        .key("certificate")
					        .tenantId(nocRequest.getNoc().getTenantId())
					        .htmlTemplateContent(nocRequest.getNoc().getCertificateTemplate())
					        .data(new HashMap<>())
					        .isHybrid(true)
					        .build();
				 
				Resource resource = reportService.createNoSavePDF(pdfRequest);
				//try catch for testibg only
//				try {
//				    File file = new File("C:/demo/certificate.pdf");
//				    FileUtils.copyInputStreamToFile(resource.getInputStream(), file);
//				} catch (IOException e) {
//				    e.printStackTrace();
//				}
				
				DmsRequest dmsRequest = generateDmsRequestByNocApplication(resource, nocRequest.getNoc(),
						nocRequest.getRequestInfo());
				try {
					DMSResponse dmsResponse = alfrescoService.uploadAttachment(dmsRequest, nocRequest.getRequestInfo());
				} catch (IOException e) {
					throw new CustomException("UPLOAD_ATTACHMENT_FAILED", "Upload Attachment failed." + e.getMessage());
				}
			}
		}
		
		private DmsRequest generateDmsRequestByNocApplication(Resource resource,
				Noc noc, RequestInfo requestInfo) {

			DmsRequest dmsRequest = DmsRequest.builder().userId(requestInfo.getUserInfo().getId().toString())
					.objectId(noc.getId())
					.description(config.ALFRESCO_COMMON_CERTIFICATE_DESCRIPTION)
					.id(config.ALFRESCO_COMMON_CERTIFICATE_ID).type(config.ALFRESCO_COMMON_CERTIFICATE_TYPE)
					.objectName(config.ALFRESCO_BUSINESS_SERVICE).comments(config.ALFRESCO_NOC_CERTIFICATE_COMMENT)
					.status(config.STATUS_APPROVED).file(resource).servicetype(config.ALFRESCO_BUSINESS_SERVICE)
					.documentType(config.ALFRESCO_DOCUMENT_TYPE).documentId(config.ALFRESCO_COMMON_DOCUMENT_ID).build();

			return dmsRequest;
		}
}
