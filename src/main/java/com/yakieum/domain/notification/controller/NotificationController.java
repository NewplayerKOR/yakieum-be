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
 * PWA Web Push 구독 관리, 알림 세부 수신 설정·방해 금지 시간, 인앱 알림 이력함 및 테스트 알림 진단 API 컨트롤러 (API_SPEC.md 10.1~10.10절).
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
	 * PWA Web Push 구독 등록 (POST /api/v1/notifications/subscriptions).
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
	 * PWA Web Push 구독 해제 (DELETE /api/v1/notifications/subscriptions).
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
	 * 알림 세부 수신 설정 및 방해 금지 시간 조회 (GET /api/v1/notifications/preferences).
	 */
	@GetMapping("/preferences")
	public ResponseEntity<ApiResponse<NotificationPreferencesResponse>> getPreferences(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		NotificationPreferencesResponse response = notificationPreferenceService.getPreferences(principal.userId());
		return ResponseEntity.ok(ApiResponse.ok("알림 설정을 조회했습니다.", response));
	}

	/**
	 * 알림 세부 수신 설정 및 방해 금지 시간 부분 수정 (PATCH /api/v1/notifications/preferences).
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
	 * 인앱 알림 이력함 조회 (GET /api/v1/notifications).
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
	 * 인앱 알림 단건 읽음 처리 (PATCH /api/v1/notifications/{notificationId}/read).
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
	 * 인앱 알림 전체 일괄 읽음 처리 (PATCH /api/v1/notifications/read-all).
	 */
	@PatchMapping("/read-all")
	public ResponseEntity<ApiResponse<NotificationReadAllResponse>> markAllAsRead(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		NotificationReadAllResponse response = notificationHistoryService.markAllAsRead(principal.userId());
		return ResponseEntity.ok(ApiResponse.ok("미읽음 알림을 모두 읽음 처리했습니다.", response));
	}

	/**
	 * 본인 활성 단말 Web Push 테스트 알림 즉시 발송 및 연동 상태 진단 (POST /api/v1/notifications/test).
	 */
	@PostMapping("/test")
	public ResponseEntity<ApiResponse<NotificationTestResponse>> sendTestNotification(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		NotificationTestResponse response = webPushNotificationService.sendTestNotification(principal.userId());
		String message = resolveTestNotificationMessage(response);
		return ResponseEntity.ok(ApiResponse.ok(message, response));
	}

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
