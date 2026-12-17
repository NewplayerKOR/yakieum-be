package com.yakieum.global.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬·테스트 및 R2 비활성화 환경에서 외부 네트워크 호출 없이
 * 공개 URL 생성과 로그 출력으로 오브젝트 스토리지 동작을 대체한다.
 * {@code yakieum.storage.r2.enabled}가 {@code false}이거나 미설정이면 기본 구현체로 등록한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "yakieum.storage.r2", name = "enabled", havingValue = "false", matchIfMissing = true)
public class MockObjectStorageClient implements ObjectStorageClient {

	private final R2StorageProperties properties;

	/**
	 * 실제 외부 전송 없이 메타데이터를 로깅하고 설정된 공개 기본 URL 기반 모의 조회 URL을 반환한다.
	 */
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

	/**
	 * 실제 외부 삭제 호출 대신 대상 객체 키를 정보 로그로 기록한다.
	 */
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
