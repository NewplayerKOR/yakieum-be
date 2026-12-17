package com.yakieum.global.storage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * DB 트랜잭션이 성공적으로 커밋된 직후({@code AFTER_COMMIT})에만 외부 오브젝트 스토리지(R2) 삭제를 실행한다.
 *
 * <p>외부 R2 삭제를 DB 트랜잭션과 분리하는 이유는 두 가지이다.
 * 첫째, DB 롤백 시 기존 프로필 이미지가 이미 삭제되어 깨진 링크가 남는 오삭제 사고를 방지한다.
 * 둘째, 외부 HTTP I/O 동안 DB 커넥션을 점유하지 않도록 해 커넥션 풀 고갈을 예방한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StorageObjectDeleteEventListener {

	private final ObjectStorageClient objectStorageClient;

	/**
	 * 트랜잭션 커밋 후 전달된 {@link StorageObjectDeleteEvent}의 각 객체 키를 순차 삭제한다.
	 * 개별 키 삭제 중 예외가 발생해도 경고 로그만 남기고 나머지 키 정리를 계속 진행한다.
	 *
	 * @param event 커밋된 도메인 작업이 발행한 스토리지 객체 삭제 이벤트 (null 또는 빈 목록이면 무시한다)
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onStorageObjectDelete(StorageObjectDeleteEvent event) {
		if (event == null || event.objectKeys().isEmpty()) {
			return;
		}
		for (String objectKey : event.objectKeys()) {
			try {
				objectStorageClient.delete(objectKey);
			} catch (RuntimeException ex) {
				// 단건 R2 삭제 실패가 후속 객체 정리나 이미 커밋된 비즈니스 응답에 영향을 주지 않도록 격리한다.
				log.warn(
						"트랜잭션 커밋 후 오브젝트 스토리지 정리 중 오류가 발생했습니다. key={}, reason={}",
						objectKey,
						ex.getMessage()
				);
			}
		}
	}
}
