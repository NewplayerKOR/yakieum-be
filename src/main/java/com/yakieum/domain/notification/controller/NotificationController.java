package com.yakieum.domain.notification.controller;

import com.yakieum.domain.notification.dto.NotificationHistoryResponse;
import com.yakieum.domain.notification.dto.NotificationPreferencesResponse;
import com.yakieum.domain.notification.dto.NotificationPreferencesUpdateRequest;
import com.yakieum.domain.notification.dto.NotificationReadAllResponse;
import com.yakieum.domain.notification.dto.NotificationReadResponse;
import com.yakieum.domain.notification.dto.NotificationTestResponse;
import com.yakieum.domain.notification.dto.PushSubscriptionCreateRequest;
import com.yakieum.domain.notification.dto.PushSubscriptionDeleteRequest;
import com.yakieum.domain.notification.dto.PushSubscriptionResponse;
import com.yakieum.domain.notification.service.NotificationHistoryService;
import com.yakieum.domain.notification.service.NotificationPreferenceService;
import com.yakieum.domain.notification.service.PushSubscriptionService;
import com.yakieum.domain.notification.service.WebPushNotificationService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * PWA Web Push 단말 구독 관리, 알림 세부 수신 설정·방해 금지 시간, 인앱 알림 이력함 및
 * 테스트 푸시 진단 엔드포인트를 제공한다 (API_SPEC.md 10.1~10.10절).
 *
 * <p>모든 엔드포인트는 유효한 JWT Access Token 인증을 요구하며 {@link CustomUserPrincipal}로
 * 식별한 본인 계정의 구독·설정·알림 이력만 조회하거나 수정한다.
 * 테스트 알림 발송 경로({@code POST /api/v1/notifications/test})에는 {@code RateLimitFilter}의
 * 회원 단위 호출 횟수 제한이 추가로 적용된다.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

	private final PushSubscriptionService pushSubscriptionService;
	private final NotificationPreferenceService notificationPreferenceService;
	private final NotificationHistoryService notificationHistoryService;
	private final WebPushNotificationService webPushNotificationService;

	/**
	 * 인증 회원의 PWA Web Push 단말 구독을 등록하거나 기존 {@code endpoint} 정보를 갱신한다
	 * ({@code POST /api/v1/notifications/subscriptions}).
	 *
	 * <p>동일 {@code endpoint}가 이미 존재하면 소유 회원과 암호화 키({@code p256dh}, {@code auth})를
	 * 최신 값으로 갱신하고 활성 상태로 복구하며 {@code 201 Created}를 반환한다.
	 *
	 * @param principal JWT 인증 주체
	 * @param request   브라우저 Push API에서 발급받은 구독 등록 요청 DTO
	 * @return 등록·갱신된 구독 식별자와 활성 상태 응답
	 */
	@PostMapping("/subscriptions")
	public ResponseEntity<ApiResponse<PushSubscriptionResponse>> registerSubscription(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@Valid @RequestBody PushSubscriptionCreateRequest request
	) {
		PushSubscriptionResponse response = pushSubscriptionService.registerSubscription(
				principal.userId(),
				request
		);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok("Web Push 구독이 등록되었습니다.", response));
	}

	/**
	 * 인증 회원의 특정 {@code endpoint} Web Push 단말 구독을 비활성화한다
	 * ({@code DELETE /api/v1/notifications/subscriptions}).
	 *
	 * <p>이미 해제되었거나 존재하지 않는 {@code endpoint}라도 오류를 발생시키지 않고 멱등하게 {@code 200 OK}를 반환한다.
	 *
	 * @param principal JWT 인증 주체
	 * @param request   해제할 대상 {@code endpoint}를 담은 요청 DTO
	 * @return 빈 데이터({@code Void}) 성공 응답
	 */
	@DeleteMapping("/subscriptions")
	public ResponseEntity<ApiResponse<Void>> unregisterSubscription(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@Valid @RequestBody PushSubscriptionDeleteRequest request
	) {
		pushSubscriptionService.unregisterSubscription(principal.userId(), request);
		return ResponseEntity.ok(ApiResponse.ok("Web Push 구독이 해제되었습니다.", null));
	}

	/**
	 * 인증 회원의 알림 세부 수신 설정, 방해 금지 시간 및 기준 타임존을 조회한다
	 * ({@code GET /api/v1/notifications/preferences}).
	 *
	 * @param principal JWT 인증 주체
	 * @return 현재 알림 수신 설정 및 방해 금지 시간 응답
	 */
	@GetMapping("/preferences")
	public ResponseEntity<ApiResponse<NotificationPreferencesResponse>> getPreferences(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		NotificationPreferencesResponse response = notificationPreferenceService.getPreferences(principal.userId());
		return ResponseEntity.ok(ApiResponse.ok("알림 설정을 조회했습니다.", response));
	}

	/**
	 * 인증 회원의 알림 세부 수신 설정과 방해 금지 시간을 부분 수정한다
	 * ({@code PATCH /api/v1/notifications/preferences}).
	 *
	 * <p>요청 본문({@code required = false})이 비어 있거나 개별 필드가 {@code null}이면 기존 설정을 유지한다.
	 * 최종 상태에서 방해 금지 시간이 활성화되어 있으면 시작·종료 시각이 모두 존재하고 서로 달라야 하며,
	 * 위반 시 서비스 계층에서 {@code COMMON_INVALID_INPUT} 예외가 발생한다.
	 *
	 * @param principal JWT 인증 주체
	 * @param request   변경할 항목만 선택적으로 담은 부분 수정 요청 DTO(생략 가능)
	 * @return 수정이 반영된 알림 수신 설정 응답
	 */
	@PatchMapping("/preferences")
	public ResponseEntity<ApiResponse<NotificationPreferencesResponse>> updatePreferences(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@RequestBody(required = false) NotificationPreferencesUpdateRequest request
	) {
		NotificationPreferencesResponse response = notificationPreferenceService.updatePreferences(
				principal.userId(),
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("알림 설정을 수정했습니다.", response));
	}

	/**
	 * 인증 회원의 인앱 알림 이력함을 최신순으로 페이지네이션 조회한다
	 * ({@code GET /api/v1/notifications}).
	 *
	 * <p>{@code unreadOnly} 필터 여부와 무관하게 전체 미읽음 건수({@code unreadCount})를 함께 반환하며,
	 * {@code page}는 0 미만일 때 0으로, {@code size}는 0 이하일 때 20·최대 50으로 서비스 계층에서 보정한다.
	 *
	 * @param principal  JWT 인증 주체
	 * @param unreadOnly {@code true}이면 미읽음 알림만 필터링해 조회한다(기본값 {@code false})
	 * @param page       0부터 시작하는 페이지 번호(기본값 {@code 0})
	 * @param size       페이지당 항목 수(기본값 {@code 20}, 최대 {@code 50})
	 * @return 전체 미읽음 건수와 페이지네이션된 알림 이력 응답
	 */
	@GetMapping
	public ResponseEntity<ApiResponse<NotificationHistoryResponse>> getNotifications(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@RequestParam(name = "unreadOnly", defaultValue = "false") boolean unreadOnly,
			@RequestParam(name = "page", defaultValue = "0") int page,
			@RequestParam(name = "size", defaultValue = "20") int size
	) {
		NotificationHistoryResponse response = notificationHistoryService.getNotifications(
				principal.userId(),
				unreadOnly,
				page,
				size
		);
		return ResponseEntity.ok(ApiResponse.ok("알림 이력을 조회했습니다.", response));
	}

	/**
	 * 본인 소유의 단건 인앱 알림을 읽음 처리한다
	 * ({@code PATCH /api/v1/notifications/{notificationId}/read}).
	 *
	 * <p>존재하지 않거나 타인 소유의 알림이면 {@code 404 NOTIFICATION_NOT_FOUND}를 반환한다.
	 * 이미 읽음 상태인 알림은 최초 {@code readAt}을 유지한 채 멱등하게 {@code 200 OK}를 반환한다.
	 *
	 * @param principal      JWT 인증 주체
	 * @param notificationId 읽음 처리할 인앱 알림 식별자
	 * @return 읽음 상태와 최초 읽음 시각이 담긴 응답
	 */
	@PatchMapping("/{notificationId}/read")
	public ResponseEntity<ApiResponse<NotificationReadResponse>> markAsRead(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long notificationId
	) {
		NotificationReadResponse response = notificationHistoryService.markAsRead(
				principal.userId(),
				notificationId
		);
		return ResponseEntity.ok(ApiResponse.ok("알림을 읽음 처리했습니다.", response));
	}

	/**
	 * 본인 소유의 모든 미읽음 인앱 알림을 일괄 읽음 처리한다
	 * ({@code PATCH /api/v1/notifications/read-all}).
	 *
	 * @param principal JWT 인증 주체
	 * @return 이번 요청으로 읽음 처리된 알림 건수 응답
	 */
	@PatchMapping("/read-all")
	public ResponseEntity<ApiResponse<NotificationReadAllResponse>> markAllAsRead(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		NotificationReadAllResponse response = notificationHistoryService.markAllAsRead(principal.userId());
		return ResponseEntity.ok(ApiResponse.ok("미읽음 알림을 모두 읽음 처리했습니다.", response));
	}

	/**
	 * 본인 활성 단말 전체로 테스트 Web Push를 즉시 발송하고 푸시 연동 상태를 진단한다
	 * ({@code POST /api/v1/notifications/test}).
	 *
	 * <p>진단 전용 요청이므로 인앱 알림 이력함({@code notification_logs})에는 적재하지 않는다.
	 * 방해 금지 시간대라도 사용자 명시 진단 요청이므로 즉시 발송하며, 발송 과정에서 HTTP 404/410으로
	 * 확인된 만료 구독은 일괄 비활성화한다.
	 *
	 * @param principal JWT 인증 주체
	 * @return VAPID·수신 설정 상태와 단말별 발송 성공·실패·만료 집계 응답
	 */
	@PostMapping("/test")
	public ResponseEntity<ApiResponse<NotificationTestResponse>> sendTestNotification(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		NotificationTestResponse response = webPushNotificationService.sendTestNotification(principal.userId());
		String message = resolveTestNotificationMessage(response);
		return ResponseEntity.ok(ApiResponse.ok(message, response));
	}

	// 진단 결과 우선순위(푸시 비활성 -> 활성 구독 없음 -> 1건 이상 성공 -> 전부 실패/만료)에 따라 응답 메시지를 결정한다.
	private String resolveTestNotificationMessage(NotificationTestResponse response) {
		if (!response.pushEnabled()) {
			return "전체 푸시 알림 수신 설정이 꺼져 있어 테스트 알림을 발송하지 않았습니다.";
		}
		if (response.activeSubscriptionCount() == 0) {
			return "등록된 활성 푸시 구독 기기가 없어 테스트 알림을 발송하지 않았습니다.";
		}
		if (response.sentCount() > 0) {
			return "활성 구독 " + response.activeSubscriptionCount() + "개 기기로 테스트 알림을 발송했습니다.";
		}
		return "테스트 알림 발송에 실패했거나 만료된 구독만 감지되었습니다.";
	}
}
