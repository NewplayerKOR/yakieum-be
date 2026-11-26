package com.yakieum.global.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬·테스트 및 R2 비활성화 환경에서 외부 스토리지 호출 없이 공개 URL과 로그로 동작을 대체하는 Mock 구현체.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "yakieum.storage.r2", name = "enabled", havingValue = "false", matchIfMissing = true)
public class MockObjectStorageClient implements ObjectStorageClient {

	private final R2StorageProperties properties;

	@Override
	public String upload(String objectKey, byte[] content, String contentType) {
		String normalizedKey = normalizeKey(objectKey);
		String publicUrl = properties.resolvedPublicBaseUrl() + "/" + normalizedKey;
		log.info(
				"[MockObjectStorage] upload key={} contentType={} sizeBytes={} url={}",
				normalizedKey,
				contentType,
				content == null ? 0 : content.length,
				publicUrl
		);
		return publicUrl;
	}

	@Override
	public void delete(String objectKey) {
		if (objectKey == null || objectKey.isBlank()) {
			return;
		}
		log.info("[MockObjectStorage] delete key={}", normalizeKey(objectKey));
	}

	private String normalizeKey(String objectKey) {
		String trimmed = objectKey.trim();
		while (trimmed.startsWith("/")) {
			trimmed = trimmed.substring(1);
		}
		return trimmed;
	}
}
