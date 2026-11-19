package com.phillog.domain.medication.client;

import com.phillog.domain.drug.client.MfdsResponseSupport;
import com.phillog.domain.medication.config.PrescriptionOcrProperties;
import com.phillog.domain.medication.dto.OcrExtractionResult;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.util.Base64;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 외부 Vision/OCR API 활성화({@code phillog.ocr.enabled=true}) 시 메모리 이미지를 전송해 약품 초안을 추출하는 어댑터.
 */
@Component
@ConditionalOnProperty(prefix = "phillog.ocr", name = "enabled", havingValue = "true")
public class ExternalVisionOcrClient implements PrescriptionOcrClient {

	private final PrescriptionOcrProperties properties;
	private final RestClient restClient;
	private final JsonMapper jsonMapper;

	@Autowired
	public ExternalVisionOcrClient(
			PrescriptionOcrProperties properties,
			JsonMapper jsonMapper
	) {
		this(
				properties,
				MfdsResponseSupport.createRestClientBuilder(
						properties.resolvedConnectTimeoutMs(),
						properties.resolvedReadTimeoutMs()
				),
				jsonMapper
		);
	}

	public ExternalVisionOcrClient(
			PrescriptionOcrProperties properties,
			RestClient.Builder restClientBuilder,
			JsonMapper jsonMapper
	) {
		this.properties = properties;
		this.restClient = restClientBuilder.build();
		this.jsonMapper = jsonMapper;
	}

	@Override
	public OcrExtractionResult extract(byte[] imageBytes, String contentType, String originalFilename) {
		String endpointUrl = properties.endpointUrl() == null ? "" : properties.endpointUrl().trim();
		String apiKey = properties.apiKey() == null ? "" : properties.apiKey().trim();
		if (endpointUrl.isEmpty() || apiKey.isEmpty()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		try {
			Map<String, Object> payload = Map.of(
					"contentType", contentType,
					"imageBase64", Base64.getEncoder().encodeToString(imageBytes)
			);
			String rawJson = restClient.post()
					.uri(endpointUrl)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
					.contentType(MediaType.APPLICATION_JSON)
					.body(payload)
					.retrieve()
					.body(String.class);

			if (rawJson == null || rawJson.isBlank()) {
				throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
			}
			OcrExtractionResult parsed = jsonMapper.readValue(rawJson, OcrExtractionResult.class);
			if (parsed == null || parsed.items() == null) {
				throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
			}
			String provider = (parsed.provider() != null && !parsed.provider().isBlank())
					? parsed.provider()
					: properties.resolvedProviderName();
			return new OcrExtractionResult(provider, parsed.items());
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | JacksonException | IllegalStateException ex) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
	}
}
