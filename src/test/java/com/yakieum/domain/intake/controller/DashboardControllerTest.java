package com.yakieum.domain.intake.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.intake.dto.DashboardProfileSummaryResponse;
import com.yakieum.domain.intake.dto.DashboardTodayResponse;
import com.yakieum.domain.intake.service.DashboardService;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.error.GlobalExceptionHandler;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtTokenProvider;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * DashboardController 웹 슬라이스 테스트 (GET /api/v1/dashboard/today).
 */
@WebMvcTest(controllers = DashboardController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class DashboardControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private DashboardService dashboardService;

	@Test
	@DisplayName("GET /api/v1/dashboard/today 호출 시 200 OK와 가족 전체 오늘 복약 대시보드 응답을 반환한다")
	void getTodayDashboardReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		LocalDate targetDate = LocalDate.of(2026, 11, 19);
		OffsetDateTime nextTime = OffsetDateTime.of(2026, 11, 19, 19, 30, 0, 0, ZoneOffset.ofHours(9));

		DashboardTodayResponse response = new DashboardTodayResponse(
				targetDate,
				2,
				3,
				1,
				2L,
				List.of(
						new DashboardProfileSummaryResponse(
								10L,
								"홍길동",
								RelationshipType.SELF,
								null,
								ProfileRole.OWNER,
								3,
								2,
								1,
								0,
								0,
								0,
								66.7,
								nextTime,
								0
						),
						new DashboardProfileSummaryResponse(
								12L,
								"어머니",
								RelationshipType.PARENT,
								"https://media.ttagyulab.com/profiles/12/avatar.jpg",
								ProfileRole.CAREGIVER_EDITOR,
								4,
								1,
								2,
								0,
								1,
								0,
								25.0,
								OffsetDateTime.of(2026, 11, 19, 13, 0, 0, 0, ZoneOffset.ofHours(9)),
								1
						)
				)
		);

		when(dashboardService.getTodayDashboard(1L, targetDate)).thenReturn(response);

		mockMvc.perform(get("/api/v1/dashboard/today")
						.param("date", "2026-11-19")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("가족 전체 오늘 복약 대시보드를 조회했습니다."))
				.andExpect(jsonPath("$.data.date").value("2026-11-19"))
				.andExpect(jsonPath("$.data.totalProfiles").value(2))
				.andExpect(jsonPath("$.data.totalPendingCount").value(3))
				.andExpect(jsonPath("$.data.totalMissedCount").value(1))
				.andExpect(jsonPath("$.data.unreadNotificationCount").value(2))
				.andExpect(jsonPath("$.data.profiles[0].profileId").value(10))
				.andExpect(jsonPath("$.data.profiles[0].profileImageUrl").value((Object) null))
				.andExpect(jsonPath("$.data.profiles[0].accessRole").value("OWNER"))
				.andExpect(jsonPath("$.data.profiles[0].adherenceRate").value(66.7))
				.andExpect(jsonPath("$.data.profiles[1].profileId").value(12))
				.andExpect(jsonPath("$.data.profiles[1].profileImageUrl")
						.value("https://media.ttagyulab.com/profiles/12/avatar.jpg"))
				.andExpect(jsonPath("$.data.profiles[1].accessRole").value("CAREGIVER_EDITOR"))
				.andExpect(jsonPath("$.data.profiles[1].lowStockMedicationCount").value(1));
	}

	@Test
	@DisplayName("GET /api/v1/dashboard/today에 date 파라미터 생략 시 null로 서비스에 위임한다")
	void getTodayDashboardWithoutDateParam() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		LocalDate today = LocalDate.of(2026, 11, 19);

		when(dashboardService.getTodayDashboard(1L, null))
				.thenReturn(new DashboardTodayResponse(today, 0, 0, 0, 0L, List.of()));

		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.date").value("2026-11-19"))
				.andExpect(jsonPath("$.data.totalProfiles").value(0));
	}

	@Test
	@DisplayName("GET /api/v1/dashboard/today에 잘못된 날짜 포맷을 전달하면 400 COMMON_INVALID_INPUT을 반환한다")
	void invalidDateFormatReturns400() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");

		mockMvc.perform(get("/api/v1/dashboard/today")
						.param("date", "2026-99-99")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}

	@Test
	@DisplayName("미인증 사용자가 GET /api/v1/dashboard/today 호출 시 401 AUTH_UNAUTHORIZED를 반환한다")
	void unauthenticatedReturns401() throws Exception {
		mockMvc.perform(get("/api/v1/dashboard/today"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));
	}
}
