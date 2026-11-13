package com.phillog.domain.notification.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.notification.dto.PushSubscriptionResponse;
import com.phillog.domain.notification.service.PushSubscriptionService;
import com.phillog.global.config.SecurityConfig;
import com.phillog.global.error.GlobalExceptionHandler;
import com.phillog.global.security.JwtAccessDeniedHandler;
import com.phillog.global.security.JwtAuthenticationEntryPoint;
import com.phillog.global.security.JwtAuthenticationFilter;
import com.phillog.global.security.JwtTokenProvider;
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
 * NotificationController 웹 슬라이스 테스트.
 */
@WebMvcTest(controllers = NotificationController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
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

	@Test
	@DisplayName("POST /api/v1/notifications/subscriptions 호출 시 201 Created와 구독 정보를 반환한다")
	void registerSubscriptionReturns201() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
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
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");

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
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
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
	@DisplayName("인증 토큰 없이 알림 구독 API를 호출하면 401 Unauthorized를 반환한다")
	void subscriptionEndpointsRequireAuthentication() throws Exception {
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
	}
}
