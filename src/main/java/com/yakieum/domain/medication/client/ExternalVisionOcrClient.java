package com.yakieum.domain.medication.client;

import com.yakieum.domain.drug.client.MfdsResponseSupport;
import com.yakieum.domain.medication.config.PrescriptionOcrProperties;
import com.yakieum.domain.medication.dto.OcrExtractionResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.util.Base64;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 범용 외부 Vision/OCR 게이트웨이({@code yakieum.ocr.provider=custom}) 어댑터이다.
 *
 * <p>외부 게이트웨이 규약에 맞춰 {@code contentType}과 Base64 인코딩 이미지를 Bearer 인증으로 POST 전송하고,
 * 응답 본문을 {@link OcrExtractionResult}로 직접 역직렬화한다.
 */
public class ExternalVisionOcrClient implements PrescriptionOcrClient {

	private final PrescriptionOcrProperties properties;
	private final RestClient restClient;
	private final JsonMapper jsonMapper;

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

	/**
	 * 단위·통합 테스트에서 커스텀 {@link RestClient.Builder}를 주입하기 위한 보조 생성자이다.
	 */
	public ExternalVisionOcrClient(
			PrescriptionOcrProperties properties,
			RestClient.Builder restClientBuilder,
			JsonMapper jsonMapper
	) {
		this.properties = properties;
		this.restClient = restClientBuilder.build();
		this.jsonMapper = jsonMapper;
	}

	/**
	 * 설정된 커스텀 Vision/OCR 엔드포인트를 호출해 약품 후보 목록을 추출한다.
	 *
	 * @throws BusinessException 엔드포인트·API 키가 미설정이거나 외부 호출·역직렬화에 실패하면 {@link ErrorCode#OCR_EXTERNAL_API_ERROR}를 발생시킨다.
	 */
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
			// 외부 게이트웨이가 provider 식별자를 생략한 경우 설정의 기본 프로바이더명으로 보완한다.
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
