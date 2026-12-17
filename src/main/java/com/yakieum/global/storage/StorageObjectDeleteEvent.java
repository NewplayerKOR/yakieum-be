package com.yakieum.global.storage;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 도메인 DB 트랜잭션 커밋 완료({@code AFTER_COMMIT}) 이후 오브젝트 스토리지(Cloudflare R2)에서
 * 이전·삭제 대상 객체 키를 일괄 정리하기 위한 도메인 이벤트를 표현한다.
 * 프로필 이미지 교체·삭제·회원탈퇴 트랜잭션 내부에서 발행하고 {@link StorageObjectDeleteEventListener}가 소비한다.
 *
 * @param objectKeys 공백 제거 및 중복 제거가 완료된 불변 삭제 대상 객체 키 목록
 */
public record StorageObjectDeleteEvent(List<String> objectKeys) {

	/**
	 * null·공백 항목을 걸러내고 삽입 순서를 유지한 채 중복 객체 키를 제거해 불변 목록으로 정규화한다.
	 */
	public StorageObjectDeleteEvent {
		if (objectKeys == null || objectKeys.isEmpty()) {
			objectKeys = List.of();
		} else {
			LinkedHashSet<String> cleaned = new LinkedHashSet<>();
			for (String key : objectKeys) {
				if (key != null && !key.isBlank()) {
					cleaned.add(key.trim());
				}
			}
			objectKeys = List.copyOf(cleaned);
		}
	}

	public static StorageObjectDeleteEvent ofSingle(String objectKey) {
		return new StorageObjectDeleteEvent(objectKey != null ? List.of(objectKey) : List.of());
	}

	public static StorageObjectDeleteEvent ofAll(Collection<String> objectKeys) {
		return new StorageObjectDeleteEvent(objectKeys != null ? List.copyOf(objectKeys) : List.of());
	}
}
