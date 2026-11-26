package com.yakieum.global.storage;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 도메인 DB 트랜잭션 커밋 완료(AFTER_COMMIT) 이후 오브젝트 스토리지(Cloudflare R2)에서
 * 이전·삭제 대상 객체 키를 일괄 정리하기 위한 이벤트.
 */
public record StorageObjectDeleteEvent(List<String> objectKeys) {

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
