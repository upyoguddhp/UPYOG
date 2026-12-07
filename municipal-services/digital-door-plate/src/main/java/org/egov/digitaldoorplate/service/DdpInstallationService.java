package org.egov.digitaldoorplate.service;

import java.util.Map;

import org.egov.digitaldoorplate.repository.ServiceRequestRepository;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Passes installation requests to garbage-service, which owns the plate data and
 * applies the access, validation and history rules in one transaction. The body
 * is forwarded as received so that no user or role detail is lost on the way.
 * Validation errors of garbage-service reach the caller unchanged.
 */
@Service
public class DdpInstallationService {

	@Autowired
	private ServiceRequestRepository serviceRequestRepository;

	@Value("${egov.garbage.service.host}")
	private String garbageServiceHost;

	@Value("${egov.garbage.installation.search.endpoint}")
	private String searchEndpoint;

	@Value("${egov.garbage.installation.update.endpoint}")
	private String updateEndpoint;

	public Map<String, Object> searchPending(Map<String, Object> request) {
		return forward(searchEndpoint, request, "INSTALLATION_SEARCH_FAILED",
				"Unable to load the plates waiting for installation. Please try again.");
	}

	public Map<String, Object> update(Map<String, Object> request) {
		// a lost response does not prove that nothing was saved, so ask for a refresh first
		return forward(updateEndpoint, request, "INSTALLATION_UPDATE_UNCONFIRMED",
				"Unable to confirm that the installation was saved. Refresh the list before trying again.");
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> forward(String endpoint, Map<String, Object> request, String errorCode,
			String errorMessage) {
		try {
			Object response = serviceRequestRepository
					.fetchResult(new StringBuilder(garbageServiceHost).append(endpoint), request)
					.orElseThrow(() -> new CustomException(errorCode, errorMessage));
			return (Map<String, Object>) response;
		} catch (CustomException e) {
			// the repository has already logged the cause; it holds internal addresses
			throw new CustomException(errorCode, errorMessage);
		}
	}
}
