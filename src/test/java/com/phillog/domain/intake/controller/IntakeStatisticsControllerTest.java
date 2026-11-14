package com.phillog.domain.intake.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.intake.dto.AdherenceStatisticsResponse;
import com.phillog.domain.intake.dto.MedicationAdherenceResponse;
import com.phillog.domain.intake.service.IntakeStatisticsService;
import com.phillog.global.config.SecurityConfig;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import com.phillog.global.error.GlobalExceptionHandler;
import com.phillog.global.security.JwtAccessDeniedHandler;
import com.phillog.global.security.JwtAuthenticationEntryPoint;
import com.phillog.global.security.JwtAuthenticationFilter;
import com.phillog.global.security.JwtTokenProvider;
import java.time.LocalDate;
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
 * IntakeStatisticsController 웹 슬라이스 테스트.
 */
@WebMvcTest(controllers = IntakeStatisticsController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class IntakeStatisticsControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private IntakeStatisticsService intakeStatisticsService;

	@Test
	@DisplayName("GET /api/v1/profiles/{profileId}/statistics/adherence 호출 시 전체 및 약물별 순응도 리포트를 반환한다")
	void getAdherenceStatisticsReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		LocalDate startDate = LocalDate.of(2026, 11, 1);
		LocalDate endDate = LocalDate.of(2026, 11, 9);

		AdherenceStatisticsResponse response = new AdherenceStatisticsResponse(
				12L,
				startDate,
				endDate,
				92.5,
				27,
				25,
				1,
				1,
				List.of(new MedicationAdherenceResponse(201L, "타이레놀 500mg", "해열·진통약", 9, 9, 0, 100.0))
		);

		when(intakeStatisticsService.getAdherenceStatistics(1L, 12L, startDate, endDate))
				.thenReturn(response);

		mockMvc.perform(get("/api/v1/profiles/12/statistics/adherence")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("startDate", "2026-11-01")
						.param("endDate", "2026-11-09"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.profileId").value(12))
				.andExpect(jsonPath("$.data.overallAdherenceRate").value(92.5))
				.andExpect(jsonPath("$.data.totalScheduledCount").value(27))
				.andExpect(jsonPath("$.data.byMedication[0].medicationId").value(201))
				.andExpect(jsonPath("$.data.byMedication[0].groupName").value("해열·진통약"))
				.andExpect(jsonPath("$.data.byMedication[0].adherenceRate").value(100.0));
	}

	@Test
	@DisplayName("접근 권한이 없는 프로필의 순응도 통계 조회 시 403 Forbidden을 반환한다")
	void getAdherenceStatisticsReturns403WhenAccessDenied() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		LocalDate startDate = LocalDate.of(2026, 11, 1);
		LocalDate endDate = LocalDate.of(2026, 11, 9);

		when(intakeStatisticsService.getAdherenceStatistics(1L, 99L, startDate, endDate))
				.thenThrow(new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED));

		mockMvc.perform(get("/api/v1/profiles/99/statistics/adherence")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("startDate", "2026-11-01")
						.param("endDate", "2026-11-09"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));
	}
}
