package com.yakieum.global.storage;

import java.util.Collection;

/**
 * 외부 오브젝트 스토리지(Cloudflare R2 / 로컬 Mock) 업로드 및 삭제 추상화 인터페이스.
 */
public interface ObjectStorageClient {

	/**
	 * 바이너리 객체를 지정된 key로 업로드하고 공개 조회 URL을 반환한다.
	 */
	String upload(String objectKey, byte[] content, String contentType);

	/**
	 * 지정된 key의 객체를 삭제한다. 삭제 실패 시 예외를 외부로 전파하지 않고 경고 로그로 격리한다.
	 */
	void delete(String objectKey);

	/**
	 * 복수 객체 키를 순차 안전 삭제한다.
	 */
	default void deleteAll(Collection<String> objectKeys) {
		if (objectKeys == null || objectKeys.isEmpty()) {
			return;
		}
		for (String key : objectKeys) {
			if (key != null && !key.isBlank()) {
				delete(key);
			}
		}
	}
}
