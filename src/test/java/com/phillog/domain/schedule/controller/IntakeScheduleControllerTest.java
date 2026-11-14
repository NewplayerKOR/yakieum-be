package com.phillog.domain.schedule.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.schedule.dto.IntakeScheduleCreateRequest;
import com.phillog.domain.schedule.dto.IntakeScheduleResponse;
import com.phillog.domain.schedule.dto.IntakeScheduleUpdateRequest;
import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.domain.schedule.service.IntakeScheduleService;
import com.phillog.global.config.SecurityConfig;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import com.phillog.global.error.GlobalExceptionHandler;
import com.phillog.global.security.JwtAccessDeniedHandler;
import com.phillog.global.security.JwtAuthenticationEntryPoint;
import com.phillog.global.security.JwtAuthenticationFilter;
import com.phillog.global.security.JwtTokenProvider;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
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
 * IntakeScheduleController 웹 슬라이스 테스트.
 */
@WebMvcTest(controllers = IntakeScheduleController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class IntakeScheduleControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private IntakeScheduleService intakeScheduleService;

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/schedules 호출 시 201 Created와 계산된 plannedTime을 반환한다")
	void createScheduleReturns201() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		IntakeScheduleResponse response = new IntakeScheduleResponse(
				301L,
				12L,
				201L,
				"해열진통제 (타이레놀 500mg)",
				"해열·진통약",
				ScheduleType.TIME_SLOT,
				TimeSlot.MORNING,
				MealTiming.AFTER_MEAL,
				LocalTime.of(8, 0),
				null,
				List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"),
				LocalDate.of(2026, 11, 9),
				LocalDate.of(2026, 11, 23),
				true,
				true
		);

		when(intakeScheduleService.createSchedule(eq(1L), eq(12L), any(IntakeScheduleCreateRequest.class)))
				.thenReturn(response);

		String requestBody = """
				{
				  "medicationId": 201,
				  "scheduleType": "TIME_SLOT",
				  "timeSlot": "MORNING",
				  "mealTiming": "AFTER_MEAL",
				  "customPlannedTime": null,
				  "intervalHours": null,
				  "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
				  "startDate": "2026-11-09",
				  "endDate": "2026-11-23",
				  "alarmEnabled": true
				}
				""";

		mockMvc.perform(post("/api/v1/profiles/12/schedules")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.scheduleId").value(301))
				.andExpect(jsonPath("$.data.medicationGroupName").value("해열·진통약"))
				.andExpect(jsonPath("$.data.plannedTime").value("08:00:00"))
				.andExpect(jsonPath("$.data.daysOfWeek[0]").value("MON"));
	}

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/schedules 호출 시 스케줄 설정이 맞지 않으면 400 SCHEDULE_INVALID_CONFIG를 반환한다")
	void createScheduleWithInvalidConfigReturns400() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");

		when(intakeScheduleService.createSchedule(eq(1L), eq(12L), any(IntakeScheduleCreateRequest.class)))
				.thenThrow(new BusinessException(ErrorCode.SCHEDULE_INVALID_CONFIG));

		String requestBody = """
				{
				  "medicationId": 201,
				  "scheduleType": "EXACT_TIME",
				  "timeSlot": null,
				  "mealTiming": "EMPTY_STOMACH",
				  "customPlannedTime": null,
				  "startDate": "2026-11-09"
				}
				""";

		mockMvc.perform(post("/api/v1/profiles/12/schedules")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("SCHEDULE_INVALID_CONFIG"));
	}

	@Test
	@DisplayName("GET, PATCH, DELETE /api/v1/profiles/{profileId}/schedules 엔드포인트가 정상 동작한다")
	void getUpdateAndDeleteScheduleReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		IntakeScheduleResponse response = new IntakeScheduleResponse(
				301L,
				12L,
				201L,
				"타이레놀",
				"해열·진통약",
				ScheduleType.EXACT_TIME,
				null,
				MealTiming.EMPTY_STOMACH,
				LocalTime.of(6, 0),
				null,
				List.of("MON", "WED", "FRI"),
				LocalDate.of(2026, 11, 9),
				null,
				true,
				true
		);

		when(intakeScheduleService.getSchedules(1L, 12L, true, 201L))
				.thenReturn(List.of(response));
		when(intakeScheduleService.updateSchedule(eq(1L), eq(12L), eq(301L), any(IntakeScheduleUpdateRequest.class)))
				.thenReturn(response);
		doNothing().when(intakeScheduleService).deactivateSchedule(1L, 12L, 301L);

		mockMvc.perform(get("/api/v1/profiles/12/schedules")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("activeOnly", "true")
						.param("medicationId", "201"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].scheduleId").value(301))
				.andExpect(jsonPath("$.data[0].plannedTime").value("06:00:00"));

		mockMvc.perform(patch("/api/v1/profiles/12/schedules/301")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"alarmEnabled\": true}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.scheduleId").value(301));

		mockMvc.perform(delete("/api/v1/profiles/12/schedules/301")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));
	}
}
