package com.yakieum.domain.notification.event;

import com.yakieum.domain.notification.dto.PushSendResult;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 외부 트랜잭션 커넥션 반납 후 비동기 Web Push 완료를 대기하기 위해
 * 현재 스레드에서 발행된 {@link CompletableFuture} 목록을 임시 수집하는 ThreadLocal 컨텍스트.
 */
public final class WebPushDispatchAwaitContext {

	private static final ThreadLocal<List<CompletableFuture<List<PushSendResult>>>> PENDING_FUTURES =
			new ThreadLocal<>();

	private WebPushDispatchAwaitContext() {
	}

	/**
	 * 현재 스레드에 트랜잭션 외부 대기 스코프가 열려 있는지 반환한다.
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
	 * 대기 스코프가 열려 있는 경우 비동기 발송 Future를 등록하고 {@code true}를 반환한다.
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
	 * 현재 스레드의 대기 스코프를 닫고(ThreadLocal 제거) 수집된 Future 목록을 반환한다.
	 */
	public static List<CompletableFuture<List<PushSendResult>>> closeAndDrain() {
		List<CompletableFuture<List<PushSendResult>>> futures = PENDING_FUTURES.get();
		PENDING_FUTURES.remove();
		return futures != null ? futures : List.of();
	}
}
