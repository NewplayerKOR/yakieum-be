package com.yakieum.domain.notification.event;

import com.yakieum.domain.notification.dto.PushSendResult;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 외부 트랜잭션의 JDBC 커넥션 반납 이후 비동기 Web Push 완료를 대기하기 위해
 * 현재 스레드에서 발행된 {@link CompletableFuture} 목록을 임시 수집하는 ThreadLocal 컨텍스트이다.
 *
 * <p>{@link WebPushDispatchAwaitAdvisor}가 {@code @Transactional} 바깥에서 {@link #open()}과
 * {@link #closeAndDrain()}을 {@code try/finally} 쌍으로 호출해 스레드 재사용 환경의 ThreadLocal 누수를 방지한다.
 */
public final class WebPushDispatchAwaitContext {

	private static final ThreadLocal<List<CompletableFuture<List<PushSendResult>>>> PENDING_FUTURES =
			new ThreadLocal<>();

	private WebPushDispatchAwaitContext() {
	}

	/**
	 * 현재 스레드에 트랜잭션 외부 대기 스코프가 열려 있는지 반환한다.
	 *
	 * @return 대기 스코프가 활성화되어 있으면 {@code true}
	 */
	public static boolean isActive() {
		return PENDING_FUTURES.get() != null;
	}

	/**
	 * 현재 스레드에 새로운 비동기 알림 대기 스코프를 연다.
	 */
	public static void open() {
		PENDING_FUTURES.set(new ArrayList<>());
	}

	/**
	 * 대기 스코프가 열려 있으면 비동기 발송 Future를 현재 스레드 목록에 등록한다.
	 *
	 * @param future 등록할 비동기 Web Push 발송 Future({@code null}이면 목록에 추가하지 않되 활성 여부만 반환한다)
	 * @return 대기 스코프가 활성화되어 Future 등록을 수락했으면 {@code true}, 스코프가 없으면 {@code false}
	 */
	public static boolean registerIfActive(CompletableFuture<List<PushSendResult>> future) {
		List<CompletableFuture<List<PushSendResult>>> futures = PENDING_FUTURES.get();
		if (futures == null) {
			return false;
		}
		if (future != null) {
			futures.add(future);
		}
		return true;
	}

	/**
	 * 현재 스레드의 대기 스코프를 닫아 ThreadLocal을 즉시 제거하고 수집된 Future 목록을 반환한다.
	 *
	 * @return 수집된 비동기 발송 Future 목록(스코프가 없었으면 빈 리스트)
	 */
	public static List<CompletableFuture<List<PushSendResult>>> closeAndDrain() {
		List<CompletableFuture<List<PushSendResult>>> futures = PENDING_FUTURES.get();
		PENDING_FUTURES.remove();
		return futures != null ? futures : List.of();
	}
}
