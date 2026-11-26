package com.yakieum.domain.notification.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.notification.config.NotificationConfig;
import com.yakieum.domain.notification.service.IntakeNotificationBatchService;
import com.yakieum.domain.notification.service.NotificationHistoryService;
import com.yakieum.domain.notification.service.SchedulerDueCacheService;
import com.yakieum.domain.notification.service.SchedulerLockManager;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.error.GlobalExceptionHandler;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * SCHEDULER_TRIGGER_SECRET 미설정 상태에서의 /api/internal/scheduler/** Fail-Closed 403 차단 검증 슬라이스 테스트.
 */
@WebMvcTest(controllers = InternalSchedulerController.class)
@Import({
		SecurityConfig.class,
		NotificationConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"yakieum.scheduling.trigger-secret="
})
class InternalSchedulerControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private SchedulerDueCacheService schedulerDueCacheService;

	@MockitoBean
	private SchedulerLockManager schedulerLockManager;

	@MockitoBean
	private IntakeNotificationBatchService batchService;

	@MockitoBean
	private NotificationHistoryService notificationHistoryService;

	@Test
	@DisplayName("서버에 SCHEDULER_TRIGGER_SECRET이 미설정(빈 값)이면 헤더나 JWT 유무와 무관하게 항상 403 Forbidden을 반환한다")
	void schedulerEndpointsFailClosedWith403WhenServerSecretUnset() throws Exception {
		String jwt = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");

		mockMvc.perform(post("/api/internal/scheduler/tick"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false));

		mockMvc.perform(post("/api/internal/scheduler/tick")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, "any-secret"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false));

		mockMvc.perform(post("/api/internal/scheduler/daily-maintenance")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, ""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false));

		mockMvc.perform(post("/api/internal/scheduler/low-stock")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false));

		verifyNoInteractions(schedulerDueCacheService, schedulerLockManager, batchService, notificationHistoryService);
	}
}
