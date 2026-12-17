package com.yakieum.global.storage;

import java.util.Collection;

/**
 * 외부 오브젝트 스토리지(운영 {@link CloudflareR2StorageClient} / 로컬·테스트 {@link MockObjectStorageClient})의
 * 바이너리 업로드와 삭제 계약을 추상화한다.
 */
public interface ObjectStorageClient {

	/**
	 * 바이너리 객체를 지정된 키로 업로드하고 공개 조회 URL을 반환한다.
	 *
	 * @param objectKey   저장소 내 객체 경로 키
	 * @param content     업로드할 바이너리 데이터
	 * @param contentType 객체 MIME Content-Type
	 * @return 클라이언트가 접근할 수 있는 공개 조회 URL
	 * @throws com.yakieum.global.error.BusinessException 업로드에 실패한 경우 ({@code STORAGE_UPLOAD_FAILED})
	 */
	String upload(String objectKey, byte[] content, String contentType);

	/**
	 * 지정된 키의 객체를 삭제한다.
	 * 삭제 실패 시 예외를 외부로 전파하지 않고 경고 로그로 격리한다.
	 *
	 * @param objectKey 삭제할 객체 경로 키 (null 또는 공백이면 무시한다)
	 */
	void delete(String objectKey);

	/**
	 * 복수 객체 키를 순차적으로 안전하게 삭제한다.
	 *
	 * @param objectKeys 삭제할 객체 키 컬렉션 (null·빈 컬렉션·공백 항목은 건너뛴다)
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
