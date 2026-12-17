package com.yakieum.global.storage;

import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * AWS SDK for Java v2의 경량 S3 클라이언트({@link UrlConnectionHttpClient})로
 * Cloudflare R2 오브젝트 스토리지 업로드·삭제를 수행한다.
 * {@code yakieum.storage.r2.enabled=true} 환경에서만 활성화하며,
 * 프로필 이미지 업로드 서비스와 {@link StorageObjectDeleteEventListener}가 호출한다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "yakieum.storage.r2", name = "enabled", havingValue = "true")
public class CloudflareR2StorageClient implements ObjectStorageClient {

	// 업로드 객체 키마다 고유 식별자를 부여해 덮어쓰지 않으므로 1년 immutable CDN·브라우저 캐시를 적용한다.
	public static final String IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable";
	// Cloudflare R2 S3 호환 API는 고정 리전 값으로 "auto"를 요구한다.
	private static final String R2_REGION = "auto";

	private final R2StorageProperties properties;
	private S3Client s3Client;
	// 이 빈이 직접 생성한 S3Client만 종료 시 닫고, 테스트에서 외부 주입한 클라이언트는 건드리지 않는다.
	private boolean ownsClient;

	/**
	 * 운영·스테이징 환경에서 프로퍼티 기반으로 S3 클라이언트를 지연 초기화하는 생성자이다.
	 */
	@Autowired
	public CloudflareR2StorageClient(R2StorageProperties properties) {
		this.properties = properties;
		this.ownsClient = true;
	}

	/**
	 * 단위 테스트에서 모의 {@link S3Client}를 직접 주입하기 위한 패키지 전용 생성자이다.
	 */
	CloudflareR2StorageClient(R2StorageProperties properties, S3Client s3Client) {
		this.properties = properties;
		this.s3Client = s3Client;
		this.ownsClient = false;
	}

	/**
	 * 빈 초기화 시 R2 엔드포인트와 자격 증명 누락 여부를 즉시 검증하고 {@link S3Client}를 생성한다.
	 *
	 * @throws IllegalStateException R2가 활성화되었으나 필수 접속 설정이 비어 있는 경우
	 */
	@PostConstruct
	void initialize() {
		if (this.s3Client != null) {
			return;
		}
		String endpoint = properties.resolvedEndpoint();
		if (endpoint.isBlank()
				|| properties.accessKeyId() == null || properties.accessKeyId().isBlank()
				|| properties.secretAccessKey() == null || properties.secretAccessKey().isBlank()) {
			throw new IllegalStateException(
					"Cloudflare R2가 활성화되었으나 endpoint/accountId 또는 accessKeyId/secretAccessKey가 설정되지 않았습니다."
			);
		}
		this.s3Client = buildS3Client(endpoint);
		this.ownsClient = true;
		log.info(
				"Cloudflare R2 오브젝트 스토리지 클라이언트를 초기화했습니다. bucket={}, publicBaseUrl={}",
				properties.resolvedBucket(),
				properties.resolvedPublicBaseUrl()
		);
	}

	/**
	 * 애플리케이션 종료 시 직접 소유한 {@link S3Client} 리소스를 안전하게 해제한다.
	 */
	@PreDestroy
	void close() {
		if (this.ownsClient && this.s3Client != null) {
			this.s3Client.close();
		}
	}

	/**
	 * 바이너리 객체를 R2 버킷에 업로드하고 공개 CDN 조회 URL을 반환한다.
	 * 업로드 실패나 클라이언트 미초기화 시 내부 SDK 예외를 감추고 {@link ErrorCode#STORAGE_UPLOAD_FAILED}를 던진다.
	 *
	 * @param objectKey   버킷 내 저장 경로 키 (선행 슬래시는 자동 제거한다)
	 * @param content     업로드할 바이너리 바이트 배열
	 * @param contentType 객체의 MIME Content-Type
	 * @return 공개 기본 URL과 정규화된 키를 조합한 조회 URL
	 * @throws BusinessException 클라이언트가 미초기화되었거나 R2 업로드에 실패한 경우
	 */
	@Override
	public String upload(String objectKey, byte[] content, String contentType) {
		if (this.s3Client == null) {
			throw new BusinessException(ErrorCode.STORAGE_UPLOAD_FAILED);
		}
		String normalizedKey = normalizeKey(objectKey);
		try {
			PutObjectRequest request = PutObjectRequest.builder()
					.bucket(properties.resolvedBucket())
					.key(normalizedKey)
					.contentType(contentType)
					.contentLength((long) content.length)
					.cacheControl(IMMUTABLE_CACHE_CONTROL)
					.build();
			this.s3Client.putObject(request, RequestBody.fromBytes(content));
			return properties.resolvedPublicBaseUrl() + "/" + normalizedKey;
		} catch (RuntimeException ex) {
			log.error(
					"Cloudflare R2 객체 업로드에 실패했습니다. bucket={}, key={}, reason={}",
					properties.resolvedBucket(),
					normalizedKey,
					ex.getMessage(),
					ex
			);
			throw new BusinessException(ErrorCode.STORAGE_UPLOAD_FAILED);
		}
	}

	/**
	 * 지정된 키의 R2 객체를 삭제한다.
	 * 삭제 실패 시 예외를 외부로 전파하지 않고 경고 로그로 격리해 호출측 비즈니스 흐름을 보호한다.
	 *
	 * @param objectKey 삭제할 버킷 객체 키 (null 또는 공백이면 아무 작업도 수행하지 않는다)
	 */
	@Override
	public void delete(String objectKey) {
		if (this.s3Client == null || objectKey == null || objectKey.isBlank()) {
			return;
		}
		String normalizedKey = normalizeKey(objectKey);
		try {
			DeleteObjectRequest request = DeleteObjectRequest.builder()
					.bucket(properties.resolvedBucket())
					.key(normalizedKey)
					.build();
			this.s3Client.deleteObject(request);
		} catch (RuntimeException ex) {
			log.warn(
					"Cloudflare R2 객체 삭제 중 오류가 발생했습니다. bucket={}, key={}, reason={}",
					properties.resolvedBucket(),
					normalizedKey,
					ex.getMessage()
			);
		}
	}

	/**
	 * Cloudflare R2 S3 호환 규격에 맞춘 AWS SDK v2 {@link S3Client}를 생성한다.
	 *
	 * @param endpoint R2 S3 호환 API 엔드포인트 URL
	 * @return R2 호환 옵션과 경량 HTTP 클라이언트가 적용된 {@link S3Client}
	 */
	S3Client buildS3Client(String endpoint) {
		// R2 S3 호환 API는 청크 서명과 가상 호스트 방식 버킷 접근을 지원하지 않으므로 비활성화·경로 스타일을 강제한다.
		S3Configuration s3Configuration = S3Configuration.builder()
				.chunkedEncodingEnabled(false)
				.pathStyleAccessEnabled(true)
				.build();

		// Cloud Run 서버리스 환경의 기동 시간과 메모리 사용량을 줄이기 위해 Netty 대신 경량 UrlConnectionHttpClient를 사용한다.
		UrlConnectionHttpClient.Builder httpClientBuilder = UrlConnectionHttpClient.builder()
				.connectionTimeout(Duration.ofMillis(properties.resolvedConnectTimeoutMs()))
				.socketTimeout(Duration.ofMillis(properties.resolvedSocketTimeoutMs()));

		return S3Client.builder()
				.endpointOverride(URI.create(endpoint))
				.region(Region.of(R2_REGION))
				.credentialsProvider(StaticCredentialsProvider.create(
						AwsBasicCredentials.create(
								properties.accessKeyId().trim(),
								properties.secretAccessKey().trim()
						)
				))
				.serviceConfiguration(s3Configuration)
				// AWS SDK v2.30+ 기본 체크섬 헤더가 R2 호환 오류를 유발할 수 있어 필수 요청·응답에만 제한한다.
				.requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
				.responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
				.httpClientBuilder(httpClientBuilder)
				.build();
	}

	private String normalizeKey(String objectKey) {
		String trimmed = objectKey.trim();
		while (trimmed.startsWith("/")) {
			trimmed = trimmed.substring(1);
		}
		return trimmed;
	}
}
