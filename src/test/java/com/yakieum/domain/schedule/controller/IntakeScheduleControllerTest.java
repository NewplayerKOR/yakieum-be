package com.yakieum.domain.schedule.controller;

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

import com.yakieum.domain.schedule.dto.IntakeScheduleBatchCreateRequest;
import com.yakieum.domain.schedule.dto.IntakeScheduleBatchCreateResponse;
import com.yakieum.domain.schedule.dto.IntakeScheduleCreateRequest;
import com.yakieum.domain.schedule.dto.IntakeScheduleResponse;
import com.yakieum.domain.schedule.dto.IntakeScheduleUpdateRequest;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.service.IntakeScheduleService;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.error.GlobalExceptionHandler;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtTokenProvider;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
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

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/schedules/batch 호출 시 201 Created와 createdCount·schedules를 반환한다")
	void createSchedulesBatchReturns201() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		IntakeScheduleResponse morning = new IntakeScheduleResponse(
				301L, 12L, 201L, "해열진통제 (타이레놀 500mg)", "해열·진통약",
				ScheduleType.TIME_SLOT, TimeSlot.MORNING, MealTiming.AFTER_MEAL, LocalTime.of(8, 0), null,
				List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"),
				LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 28), true, true
		);
		IntakeScheduleResponse dinner = new IntakeScheduleResponse(
				302L, 12L, 201L, "해열진통제 (타이레놀 500mg)", "해열·진통약",
				ScheduleType.TIME_SLOT, TimeSlot.DINNER, MealTiming.AFTER_MEAL, LocalTime.of(18, 30), null,
				List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"),
				LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 28), true, true
		);
		when(intakeScheduleService.createSchedulesBatch(eq(1L), eq(12L), any(IntakeScheduleBatchCreateRequest.class)))
				.thenReturn(IntakeScheduleBatchCreateResponse.of(List.of(morning, dinner)));

		String requestBody = """
				{
				  "schedules": [
				    {
				      "medicationId": 201,
				      "scheduleType": "TIME_SLOT",
				      "timeSlot": "MORNING",
				      "mealTiming": "AFTER_MEAL",
				      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
				      "startDate": "2026-11-14",
				      "endDate": "2026-11-28",
				      "alarmEnabled": true
				    },
				    {
				      "medicationId": 201,
				      "scheduleType": "TIME_SLOT",
				      "timeSlot": "DINNER",
				      "mealTiming": "AFTER_MEAL",
				      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
				      "startDate": "2026-11-14",
				      "endDate": "2026-11-28",
				      "alarmEnabled": true
				    }
				  ]
				}
				""";

		mockMvc.perform(post("/api/v1/profiles/12/schedules/batch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("복약 스케줄 2건이 일괄 등록되었습니다."))
				.andExpect(jsonPath("$.data.createdCount").value(2))
				.andExpect(jsonPath("$.data.schedules.length()").value(2))
				.andExpect(jsonPath("$.data.schedules[0].scheduleId").value(301))
				.andExpect(jsonPath("$.data.schedules[0].medicationGroupName").value("해열·진통약"))
				.andExpect(jsonPath("$.data.schedules[1].scheduleId").value(302));
	}

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/schedules/batch 호출 시 빈 배열 또는 30건 초과는 400 COMMON_INVALID_INPUT을 반환한다")
	void createSchedulesBatchRejectsEmptyAndOverLimit() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");

		mockMvc.perform(post("/api/v1/profiles/12/schedules/batch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"schedules\": []}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		String itemJson = """
				{
				  "medicationId": 201,
				  "scheduleType": "TIME_SLOT",
				  "timeSlot": "MORNING",
				  "mealTiming": "AFTER_MEAL",
				  "startDate": "2026-11-14"
				}
				""";
		String thirtyOneItems = "{\"schedules\": [" + String.join(",", Collections.nCopies(31, itemJson)) + "]}";

		mockMvc.perform(post("/api/v1/profiles/12/schedules/batch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(thirtyOneItems))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/schedules/batch 호출 시 서비스 예외가 전파되면 표준 에러 코드를 반환한다")
	void createSchedulesBatchPropagatesBusinessException() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		when(intakeScheduleService.createSchedulesBatch(eq(1L), eq(12L), any(IntakeScheduleBatchCreateRequest.class)))
				.thenThrow(new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));

		String requestBody = """
				{
				  "schedules": [
				    {
				      "medicationId": 999,
				      "scheduleType": "TIME_SLOT",
				      "timeSlot": "MORNING",
				      "mealTiming": "AFTER_MEAL",
				      "startDate": "2026-11-14"
				    }
				  ]
				}
				""";

		mockMvc.perform(post("/api/v1/profiles/12/schedules/batch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("MEDICATION_NOT_FOUND"));
	}
}
