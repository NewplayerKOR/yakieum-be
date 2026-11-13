package com.phillog.domain.notification.controller;

import com.phillog.domain.notification.dto.PushSubscriptionCreateRequest;
import com.phillog.domain.notification.dto.PushSubscriptionDeleteRequest;
import com.phillog.domain.notification.dto.PushSubscriptionResponse;
import com.phillog.domain.notification.service.PushSubscriptionService;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * PWA Web Push 구독 등록 및 해제 엔드포인트를 제공하는 컨트롤러 (API_SPEC.md 10.1~10.2절).
 */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

	private final PushSubscriptionService pushSubscriptionService;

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
}
