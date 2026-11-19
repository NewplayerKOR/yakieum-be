package com.phillog.domain.drug.client;

import com.phillog.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.phillog.domain.drug.dto.PillIdentifyItemResponse;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.net.URI;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * 식약처 의약품 낱알식별정보 OpenAPI(MdcinGrnIdntfcInfoService01) 실연동 클라이언트.
 */
@Component
@ConditionalOnProperty(prefix = "mfds.pill-identification", name = "enabled", havingValue = "true")
public class MfdsPillIdentificationClient implements PillIdentificationClient {

	private static final String IDENTIFY_PATH = "/getMdcinGrnIdntfcInfoList01";
	private static final String RESPONSE_TYPE_JSON = "json";

	private final MfdsPillIdentificationProperties properties;
	private final RestClient restClient;
	private final JsonMapper jsonMapper;

	@Autowired
	public MfdsPillIdentificationClient(
			MfdsPillIdentificationProperties properties,
			JsonMapper jsonMapper
	) {
		this(
				properties,
				MfdsResponseSupport.createRestClientBuilder(
						properties.connectTimeoutMs(),
						properties.readTimeoutMs()
				),
				jsonMapper
		);
	}

	public MfdsPillIdentificationClient(
			MfdsPillIdentificationProperties properties,
			RestClient.Builder restClientBuilder,
			JsonMapper jsonMapper
	) {
		this.properties = properties;
		this.restClient = restClientBuilder.build();
		this.jsonMapper = jsonMapper;
	}

	@Override
	public PageResponse<PillIdentifyItemResponse> identify(
			String shape,
			String color,
			String printFront,
			String printBack,
			int page,
			int size
	) {
		try {
			URI requestUri = buildRequestUri(shape, color, printFront, printBack, page, size);
			String rawJson = restClient.get()
					.uri(requestUri)
					.retrieve()
					.body(String.class);

			MfdsPageResult<PillIdentifyItemResponse> parsed = MfdsResponseSupport.parseItems(
					jsonMapper,
					rawJson,
					PillIdentifyItemResponse.class
			);
			int totalElements = Math.max(parsed.totalCount(), parsed.items().size());
			int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
			boolean hasNext = (long) (page + 1) * size < totalElements;
			return new PageResponse<>(
					parsed.items(),
					page,
					size,
					totalElements,
					totalPages,
					hasNext
			);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | IllegalStateException ex) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
	}

	private URI buildRequestUri(
			String shape,
			String color,
			String printFront,
			String printBack,
			int page,
			int size
	) {
		String baseUrl = properties.baseUrl() == null ? "" : properties.baseUrl().trim();
		if (baseUrl.isEmpty()) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
		String normalizedBase = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(normalizedBase + IDENTIFY_PATH)
				.queryParam("serviceKey", MfdsResponseSupport.normalizeServiceKey(properties.serviceKey()))
				.queryParam("pageNo", page + 1)
				.queryParam("numOfRows", size)
				.queryParam("type", RESPONSE_TYPE_JSON);

		if (shape != null && !shape.isBlank()) {
			builder.queryParam("drug_shape", shape.trim());
		}
		if (color != null && !color.isBlank()) {
			builder.queryParam("color_class1", color.trim());
		}
		if (printFront != null && !printFront.isBlank()) {
			builder.queryParam("print_front", printFront.trim());
		}
		if (printBack != null && !printBack.isBlank()) {
			builder.queryParam("print_back", printBack.trim());
		}
		return builder.encode().build().toUri();
	}
}
