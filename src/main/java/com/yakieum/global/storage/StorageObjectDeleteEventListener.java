package com.yakieum.global.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * DB 트랜잭션 커밋 완료(AFTER_COMMIT) 이후에만 R2 오브젝트 삭제를 실행하는 리스너.
 * DB 롤백 시 기존 프로필 이미지 객체가 조기 삭제되는 사고를 방지한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StorageObjectDeleteEventListener {

	private final ObjectStorageClient objectStorageClient;

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onStorageObjectDelete(StorageObjectDeleteEvent event) {
		if (event == null || event.objectKeys().isEmpty()) {
			return;
		}
		for (String objectKey : event.objectKeys()) {
			try {
				objectStorageClient.delete(objectKey);
			} catch (RuntimeException ex) {
				log.warn(
						"트랜잭션 커밋 후 오브젝트 스토리지 정리 중 오류가 발생했습니다. key={}, reason={}",
						objectKey,
						ex.getMessage()
				);
			}
		}
	}
}
