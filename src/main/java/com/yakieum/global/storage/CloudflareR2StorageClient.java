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
 * AWS SDK for Java v2 경량 S3 클라이언트(UrlConnectionHttpClient) 기반 Cloudflare R2 스토리지 구현체 (SRS.md 5.19절).
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "yakieum.storage.r2", name = "enabled", havingValue = "true")
public class CloudflareR2StorageClient implements ObjectStorageClient {

	public static final String IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable";
	private static final String R2_REGION = "auto";

	private final R2StorageProperties properties;
	private S3Client s3Client;
	private boolean ownsClient;

	@Autowired
	public CloudflareR2StorageClient(R2StorageProperties properties) {
		this.properties = properties;
		this.ownsClient = true;
	}

	/**
	 * 단위 테스트용 S3Client 직접 주입 생성자.
	 */
	CloudflareR2StorageClient(R2StorageProperties properties, S3Client s3Client) {
		this.properties = properties;
		this.s3Client = s3Client;
		this.ownsClient = false;
	}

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

	@PreDestroy
	void close() {
		if (this.ownsClient && this.s3Client != null) {
			this.s3Client.close();
		}
	}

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

	S3Client buildS3Client(String endpoint) {
		S3Configuration s3Configuration = S3Configuration.builder()
				.chunkedEncodingEnabled(false)
				.pathStyleAccessEnabled(true)
				.build();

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
