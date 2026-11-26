package com.yakieum.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

/**
 * CloudflareR2StorageClient, R2StorageProperties 및 MockObjectStorageClient 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class CloudflareR2StorageClientTest {

	@Mock
	private S3Client s3Client;

	@Test
	@DisplayName("업로드 시 버킷, 정규화 키, Content-Type, Content-Length, immutable Cache-Control을 설정하고 공개 URL을 반환한다")
	void uploadSendsPutObjectWithImmutableCacheControlAndReturnsPublicUrl() {
		R2StorageProperties properties = new R2StorageProperties(
				true,
				"acc-123",
				null,
				"key-id",
				"secret-key",
				"yakieum-media",
				"https://media.ttagyulab.com/",
				3000L,
				10000L
		);
		CloudflareR2StorageClient client = new CloudflareR2StorageClient(properties, s3Client);
		when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
				.thenReturn(PutObjectResponse.builder().build());

		byte[] payload = new byte[]{1, 2, 3, 4, 5};
		String publicUrl = client.upload("/profiles/12/avatar.jpg", payload, "image/jpeg");

		assertThat(publicUrl).isEqualTo("https://media.ttagyulab.com/profiles/12/avatar.jpg");

		ArgumentCaptor<PutObjectRequest> requestCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
		verify(s3Client).putObject(requestCaptor.capture(), any(RequestBody.class));

		PutObjectRequest putRequest = requestCaptor.getValue();
		assertThat(putRequest.bucket()).isEqualTo("yakieum-media");
		assertThat(putRequest.key()).isEqualTo("profiles/12/avatar.jpg");
		assertThat(putRequest.contentType()).isEqualTo("image/jpeg");
		assertThat(putRequest.contentLength()).isEqualTo(5L);
		assertThat(putRequest.cacheControl()).isEqualTo(CloudflareR2StorageClient.IMMUTABLE_CACHE_CONTROL);
	}

	@Test
	@DisplayName("R2 업로드 중 SdkException 발생 시 502 STORAGE_UPLOAD_FAILED 예외로 변환한다")
	void uploadThrowsStorageUploadFailedOnSdkError() {
		R2StorageProperties properties = new R2StorageProperties(
				true,
				"acc-123",
				null,
				"key-id",
				"secret-key",
				"yakieum-media",
				"https://media.ttagyulab.com",
				3000L,
				10000L
		);
		CloudflareR2StorageClient client = new CloudflareR2StorageClient(properties, s3Client);
		when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
				.thenThrow(SdkClientException.create("R2 network timeout"));

		assertThatThrownBy(() -> client.upload("profiles/12/fail.jpg", new byte[]{1, 2}, "image/jpeg"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.STORAGE_UPLOAD_FAILED);
	}

	@Test
	@DisplayName("삭제 요청은 정규화된 키로 DeleteObject를 호출하고 예외가 발생해도 격리하며 공백 키는 무시한다")
	void deleteNormalizesKeyIsolatesErrorsAndIgnoresBlankKeys() {
		R2StorageProperties properties = new R2StorageProperties(
				true,
				"acc-123",
				null,
				"key-id",
				"secret-key",
				"yakieum-media",
				"https://media.ttagyulab.com",
				3000L,
				10000L
		);
		CloudflareR2StorageClient client = new CloudflareR2StorageClient(properties, s3Client);

		client.delete("   ");
		client.delete(null);
		verifyNoInteractions(s3Client);

		when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
				.thenReturn(DeleteObjectResponse.builder().build());
		client.delete("/profiles/12/old.jpg");

		ArgumentCaptor<DeleteObjectRequest> captor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
		verify(s3Client).deleteObject(captor.capture());
		assertThat(captor.getValue().bucket()).isEqualTo("yakieum-media");
		assertThat(captor.getValue().key()).isEqualTo("profiles/12/old.jpg");

		when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
				.thenThrow(SdkClientException.create("R2 delete failed"));
		assertThatCode(() -> client.delete("profiles/12/broken.jpg")).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("initialize는 필수 자격증명 누락 시 Fail-Fast 예외를 던지고 정상 설정 시 S3Client를 생성·종료한다")
	void initializeValidatesCredentialsAndBuildsClosableS3Client() {
		R2StorageProperties missingCreds = new R2StorageProperties(
				true,
				"",
				"",
				"",
				"",
				null,
				null,
				0L,
				0L
		);
		CloudflareR2StorageClient invalidClient = new CloudflareR2StorageClient(missingCreds);
		assertThatThrownBy(invalidClient::initialize)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("Cloudflare R2");

		R2StorageProperties validProps = new R2StorageProperties(
				true,
				"test-account-id",
				null,
				"test-access-key",
				"test-secret-key",
				null,
				null,
				0L,
				0L
		);
		assertThat(validProps.isEnabled()).isTrue();
		assertThat(validProps.resolvedEndpoint()).isEqualTo("https://test-account-id.r2.cloudflarestorage.com");
		assertThat(validProps.resolvedBucket()).isEqualTo(R2StorageProperties.DEFAULT_BUCKET);
		assertThat(validProps.resolvedPublicBaseUrl()).isEqualTo(R2StorageProperties.DEFAULT_PUBLIC_BASE_URL);
		assertThat(validProps.resolvedConnectTimeoutMs()).isEqualTo(R2StorageProperties.DEFAULT_CONNECT_TIMEOUT_MS);
		assertThat(validProps.resolvedSocketTimeoutMs()).isEqualTo(R2StorageProperties.DEFAULT_SOCKET_TIMEOUT_MS);

		CloudflareR2StorageClient realClient = new CloudflareR2StorageClient(validProps);
		assertThatCode(() -> {
			realClient.initialize();
			realClient.close();
		}).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("MockObjectStorageClient는 외부 호출 없이 publicBaseUrl 기반 공개 URL을 반환하고 삭제를 안전하게 처리한다")
	void mockObjectStorageClientReturnsPublicUrlAndHandlesDelete() {
		R2StorageProperties properties = new R2StorageProperties(
				false,
				null,
				"https://custom.r2.cloudflarestorage.com/",
				null,
				null,
				null,
				"https://media.ttagyulab.com/",
				3000L,
				10000L
		);
		assertThat(properties.resolvedEndpoint()).isEqualTo("https://custom.r2.cloudflarestorage.com");

		MockObjectStorageClient mockClient = new MockObjectStorageClient(properties);
		String url = mockClient.upload("/profiles/7/sample.png", new byte[]{1, 2, 3}, "image/png");

		assertThat(url).isEqualTo("https://media.ttagyulab.com/profiles/7/sample.png");
		assertThatCode(() -> mockClient.delete("profiles/7/sample.png")).doesNotThrowAnyException();
		assertThatCode(() -> mockClient.delete("  ")).doesNotThrowAnyException();
	}
}
