package com.yakieum.domain.notification.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.notification.dto.NotificationHistoryResponse;
import com.yakieum.domain.notification.dto.NotificationLogResponse;
import com.yakieum.domain.notification.dto.NotificationPreferencesResponse;
import com.yakieum.domain.notification.dto.NotificationReadAllResponse;
import com.yakieum.domain.notification.dto.NotificationReadResponse;
import com.yakieum.domain.notification.dto.NotificationTestResponse;
import com.yakieum.domain.notification.dto.PushSubscriptionResponse;
import com.yakieum.domain.notification.entity.NotificationType;
import com.yakieum.domain.notification.service.NotificationHistoryService;
import com.yakieum.domain.notification.service.NotificationPreferenceService;
import com.yakieum.domain.notification.service.PushSubscriptionService;
import com.yakieum.domain.notification.service.WebPushNotificationService;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.error.GlobalExceptionHandler;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.RateLimitFilter;
import com.yakieum.global.security.RedisRateLimiter;
import com.yakieum.global.security.RedisRateLimiter.RateLimitDecision;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * NotificationController 웹 슬라이스 테스트 (구독 관리, 세부 설정·방해 금지 시간, 인앱 알림 이력함, 테스트 알림 진단 및 Rate Limit).
 */
@WebMvcTest(controllers = NotificationController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		RateLimitFilter.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class NotificationControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private PushSubscriptionService pushSubscriptionService;

	@MockitoBean
	private NotificationPreferenceService notificationPreferenceService;

	@MockitoBean
	private NotificationHistoryService notificationHistoryService;

	@MockitoBean
	private WebPushNotificationService webPushNotificationService;

	@MockitoBean
	private RedisRateLimiter redisRateLimiter;

	@BeforeEach
	void setUpRateLimiter() {
		when(redisRateLimiter.checkAndConsume(anyString(), anyInt(), anyLong()))
				.thenReturn(new RateLimitDecision(true, 5, 4, 0L));
	}

	@Test
	@DisplayName("POST /api/v1/notifications/subscriptions 호출 시 201 Created와 구독 정보를 반환한다")
	void registerSubscriptionReturns201() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		when(pushSubscriptionService.registerSubscription(eq(1L), any()))
				.thenReturn(new PushSubscriptionResponse(701L, "https://fcm.googleapis.com/fcm/send/abc", true));

		mockMvc.perform(post("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "https://fcm.googleapis.com/fcm/send/abc",
								  "p256dh": "BIPUL12DLfytvTajnryr2PRd",
								  "auth": "FPssNDTKnInHVnd",
								  "userAgent": "Mozilla/5.0"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("Web Push 구독이 등록되었습니다."))
				.andExpect(jsonPath("$.data.subscriptionId").value(701))
				.andExpect(jsonPath("$.data.endpoint").value("https://fcm.googleapis.com/fcm/send/abc"))
				.andExpect(jsonPath("$.data.active").value(true));
	}

	@Test
	@DisplayName("POST /api/v1/notifications/subscriptions에서 필수 값이 누락되면 400 Bad Request를 반환한다")
	void registerSubscriptionReturns400OnInvalidInput() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");

		mockMvc.perform(post("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "",
								  "p256dh": "key"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}

	@Test
	@DisplayName("DELETE /api/v1/notifications/subscriptions 호출 시 200 OK를 반환한다")
	void unregisterSubscriptionReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		doNothing().when(pushSubscriptionService).unregisterSubscription(eq(1L), any());

		mockMvc.perform(delete("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "https://fcm.googleapis.com/fcm/send/abc"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("Web Push 구독이 해제되었습니다."))
				.andExpect(jsonPath("$.data").doesNotExist());
	}

	@Test
	@DisplayName("GET /api/v1/notifications/preferences 호출 시 200 OK와 알림 세부 설정을 반환한다")
	void getPreferencesReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		when(notificationPreferenceService.getPreferences(1L)).thenReturn(
				new NotificationPreferencesResponse(
						true,
						true,
						LocalTime.of(22, 0),
						LocalTime.of(7, 0),
						true,
						true,
						false,
						true,
						"Asia/Seoul"
				)
		);

		mockMvc.perform(get("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("알림 설정을 조회했습니다."))
				.andExpect(jsonPath("$.data.quietHoursEnabled").value(true))
				.andExpect(jsonPath("$.data.quietStartTime").value("22:00:00"))
				.andExpect(jsonPath("$.data.quietEndTime").value("07:00:00"))
				.andExpect(jsonPath("$.data.receiveCaregiverTakenAlert").value(false))
				.andExpect(jsonPath("$.data.timezone").value("Asia/Seoul"));
	}

	@Test
	@DisplayName("PATCH /api/v1/notifications/preferences에서 방해 금지 시각 오류 시 400 COMMON_INVALID_INPUT을 반환한다")
	void updatePreferencesReturns400OnInvalidQuietHours() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		when(notificationPreferenceService.updatePreferences(eq(1L), any()))
				.thenThrow(new BusinessException(ErrorCode.COMMON_INVALID_INPUT));

		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "quietHoursEnabled": true,
								  "quietStartTime": "22:00",
								  "quietEndTime": "22:00"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}

	@Test
	@DisplayName("GET /api/v1/notifications 호출 시 미읽음 건수와 페이지네이션 알림 이력을 반환한다")
	void getNotificationsReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		NotificationLogResponse item = new NotificationLogResponse(
				9001L,
				12L,
				NotificationType.CAREGIVER_TAKEN_ALERT,
				"복약 완료 알림",
				"어머니님의 [비염약 · 코싹정] 복약을 홍길동님이 완료 기록했습니다.",
				"/profiles/12/intake-logs",
				Map.of("type", "CAREGIVER_TAKEN_ALERT", "profileId", 12, "count", 1),
				false,
				null,
				OffsetDateTime.parse("2026-11-19T08:35:00+09:00")
		);
		NotificationHistoryResponse historyResponse = new NotificationHistoryResponse(
				3L,
				new PageResponse<>(List.of(item), 0, 20, 1L, 1, false)
		);
		when(notificationHistoryService.getNotifications(1L, true, 0, 20)).thenReturn(historyResponse);

		mockMvc.perform(get("/api/v1/notifications")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("unreadOnly", "true")
						.param("page", "0")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("알림 이력을 조회했습니다."))
				.andExpect(jsonPath("$.data.unreadCount").value(3))
				.andExpect(jsonPath("$.data.notifications.content[0].notificationId").value(9001))
				.andExpect(jsonPath("$.data.notifications.content[0].notificationType").value("CAREGIVER_TAKEN_ALERT"))
				.andExpect(jsonPath("$.data.notifications.content[0].url").value("/profiles/12/intake-logs"))
				.andExpect(jsonPath("$.data.notifications.content[0].read").value(false));
	}

	@Test
	@DisplayName("PATCH /api/v1/notifications/{id}/read 호출 시 단건 읽음 200 및 타인/미존재 404 NOTIFICATION_NOT_FOUND를 반환한다")
	void markAsReadReturns200And404() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		when(notificationHistoryService.markAsRead(1L, 9001L))
				.thenReturn(new NotificationReadResponse(9001L, true, OffsetDateTime.parse("2026-11-19T12:00:00+09:00")));
		when(notificationHistoryService.markAsRead(1L, 9999L))
				.thenThrow(new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND));

		mockMvc.perform(patch("/api/v1/notifications/9001/read")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("알림을 읽음 처리했습니다."))
				.andExpect(jsonPath("$.data.notificationId").value(9001))
				.andExpect(jsonPath("$.data.read").value(true));

		mockMvc.perform(patch("/api/v1/notifications/9999/read")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
	}

	@Test
	@DisplayName("PATCH /api/v1/notifications/read-all 호출 시 updatedCount와 200 OK를 반환한다")
	void markAllAsReadReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		when(notificationHistoryService.markAllAsRead(1L)).thenReturn(new NotificationReadAllResponse(3));

		mockMvc.perform(patch("/api/v1/notifications/read-all")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("미읽음 알림을 모두 읽음 처리했습니다."))
				.andExpect(jsonPath("$.data.updatedCount").value(3));
	}

	@Test
	@DisplayName("인증 토큰 없이 알림 API를 호출하면 401 Unauthorized를 반환한다")
	void notificationEndpointsRequireAuthentication() throws Exception {
		mockMvc.perform(post("/api/v1/notifications/subscriptions")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "https://fcm.googleapis.com/fcm/send/abc",
								  "p256dh": "key",
								  "auth": "auth"
								}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

		mockMvc.perform(get("/api/v1/notifications/preferences"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

		mockMvc.perform(get("/api/v1/notifications"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

		mockMvc.perform(post("/api/v1/notifications/test"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));
	}

	@Test
	@DisplayName("POST /api/v1/notifications/test 호출 시 200 OK와 Web Push 연동 진단 결과를 반환한다")
	void sendTestNotificationReturns200WithDiagnostics() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		when(webPushNotificationService.sendTestNotification(1L)).thenReturn(
				new NotificationTestResponse(true, true, false, 1, 1, 0, 0)
		);

		mockMvc.perform(post("/api/v1/notifications/test")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "5"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "4"))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("활성 구독 1개 기기로 테스트 알림을 발송했습니다."))
				.andExpect(jsonPath("$.data.vapidEnabled").value(true))
				.andExpect(jsonPath("$.data.pushEnabled").value(true))
				.andExpect(jsonPath("$.data.quietHoursActive").value(false))
				.andExpect(jsonPath("$.data.activeSubscriptionCount").value(1))
				.andExpect(jsonPath("$.data.sentCount").value(1))
				.andExpect(jsonPath("$.data.failedCount").value(0))
				.andExpect(jsonPath("$.data.goneCount").value(0));
	}

	@Test
	@DisplayName("POST /api/v1/notifications/test가 분당 5회 한도를 초과하면 429 COMMON_TOO_MANY_REQUESTS를 반환한다")
	void sendTestNotificationReturns429WhenRateLimitExceeded() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		when(redisRateLimiter.checkAndConsume("rate-limit:notifications:test:user:1", 5, 60L))
				.thenReturn(new RateLimitDecision(false, 5, 0, 42L));

		mockMvc.perform(post("/api/v1/notifications/test")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "5"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(RateLimitFilter.CODE_TOO_MANY_REQUESTS));
	}
}
