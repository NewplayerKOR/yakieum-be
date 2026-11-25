package com.yakieum.domain.intake.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.intake.dto.DailyIntakeChecklistResponse;
import com.yakieum.domain.intake.dto.DailyIntakeSummaryResponse;
import com.yakieum.domain.intake.dto.IntakeBatchStatusItemResponse;
import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateResponse;
import com.yakieum.domain.intake.dto.IntakeLogItemResponse;
import com.yakieum.domain.intake.dto.IntakeSnoozeRequest;
import com.yakieum.domain.intake.dto.IntakeSnoozeResponse;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateResponse;
import com.yakieum.domain.intake.dto.MonthlyCalendarDayResponse;
import com.yakieum.domain.intake.dto.MonthlyIntakeCalendarResponse;
import com.yakieum.domain.intake.dto.DailyCalendarBadge;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.service.IntakeLogService;
import com.yakieum.domain.intake.service.IntakeStatisticsService;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.error.GlobalExceptionHandler;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtTokenProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
 * IntakeLogController 웹 슬라이스 테스트.
 */
@WebMvcTest(controllers = IntakeLogController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class IntakeLogControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private IntakeLogService intakeLogService;

	@MockitoBean
	private IntakeStatisticsService intakeStatisticsService;

	@Test
	@DisplayName("GET /api/v1/profiles/{profileId}/intake-logs 호출 시 일간 체크리스트와 상태 요약 정보를 반환한다")
	void getDailyChecklistReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		DailyIntakeChecklistResponse response = new DailyIntakeChecklistResponse(
				12L,
				"어머니",
				LocalDate.of(2026, 11, 9),
				new DailyIntakeSummaryResponse(2, 1, 1, 0, 0, 0),
				List.of(new IntakeLogItemResponse(
						1001L,
						301L,
						201L,
						"해열진통제 (타이레놀 500mg)",
						"해열·진통약",
						new BigDecimal("1.00"),
						DosageUnit.TABLET,
						TimeSlot.MORNING,
						MealTiming.AFTER_MEAL,
						OffsetDateTime.parse("2026-11-09T08:00:00+09:00"),
						IntakeStatus.TAKEN,
						OffsetDateTime.parse("2026-11-09T08:05:12+09:00"),
						"홍길동",
						0,
						null,
						"식후 복용 완료"
				))
		);

		when(intakeLogService.getDailyChecklist(1L, 12L, LocalDate.of(2026, 11, 9)))
				.thenReturn(response);

		mockMvc.perform(get("/api/v1/profiles/12/intake-logs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("date", "2026-11-09"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.profileId").value(12))
				.andExpect(jsonPath("$.data.summary.totalCount").value(2))
				.andExpect(jsonPath("$.data.summary.takenCount").value(1))
				.andExpect(jsonPath("$.data.logs[0].logId").value(1001))
				.andExpect(jsonPath("$.data.logs[0].medicationGroupName").value("해열·진통약"))
				.andExpect(jsonPath("$.data.logs[0].status").value("TAKEN"));
	}

	@Test
	@DisplayName("PATCH /api/v1/profiles/{profileId}/intake-logs/{logId}/status 호출 시 변경된 상태와 잔여 수량을 반환한다")
	void updateIntakeStatusReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		IntakeStatusUpdateResponse response = new IntakeStatusUpdateResponse(
				1001L,
				IntakeStatus.PENDING,
				IntakeStatus.TAKEN,
				OffsetDateTime.parse("2026-11-09T08:05:12+09:00"),
				1L,
				"홍길동",
				new BigDecimal("29.00"),
				false
		);

		when(intakeLogService.updateIntakeStatus(eq(1L), eq(12L), eq(1001L), any(IntakeStatusUpdateRequest.class)))
				.thenReturn(response);

		String requestBody = """
				{
				  "status": "TAKEN",
				  "actualTakenAt": "2026-11-09T08:05:12+09:00",
				  "note": "식후 복용 완료"
				}
				""";

		mockMvc.perform(patch("/api/v1/profiles/12/intake-logs/1001/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.previousStatus").value("PENDING"))
				.andExpect(jsonPath("$.data.currentStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(29.00));
	}

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/intake-logs/{logId}/snooze 호출 시 재알림 시각과 횟수를 반환하고, 3회 초과 시 400 에러를 반환한다")
	void snoozeIntakeLogReturns200Or400WhenExceeded() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		IntakeSnoozeResponse snoozeResponse = new IntakeSnoozeResponse(
				1002L,
				IntakeStatus.SNOOZED,
				1,
				3,
				OffsetDateTime.parse("2026-11-09T12:40:00+09:00")
		);

		when(intakeLogService.snoozeIntakeLog(eq(1L), eq(12L), eq(1002L), eq(new IntakeSnoozeRequest(10))))
				.thenReturn(snoozeResponse);
		when(intakeLogService.snoozeIntakeLog(eq(1L), eq(12L), eq(1002L), eq(new IntakeSnoozeRequest(30))))
				.thenThrow(new BusinessException(ErrorCode.INTAKE_SNOOZE_LIMIT_EXCEEDED));

		mockMvc.perform(post("/api/v1/profiles/12/intake-logs/1002/snooze")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"snoozeMinutes\": 10}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("10분 후 다시 알림이 설정되었습니다."))
				.andExpect(jsonPath("$.data.status").value("SNOOZED"))
				.andExpect(jsonPath("$.data.snoozeCount").value(1));

		mockMvc.perform(post("/api/v1/profiles/12/intake-logs/1002/snooze")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"snoozeMinutes\": 30}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INTAKE_SNOOZE_LIMIT_EXCEEDED"));
	}

	@Test
	@DisplayName("GET /api/v1/profiles/{profileId}/intake-logs/calendar 호출 시 월간 복약 캘린더 요약을 반환한다")
	void getMonthlyCalendarReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		MonthlyIntakeCalendarResponse response = new MonthlyIntakeCalendarResponse(
				12L,
				2026,
				11,
				List.of(
						new MonthlyCalendarDayResponse(
								LocalDate.of(2026, 11, 1), 3, 3, 0, 0, 100.0, DailyCalendarBadge.ALL_TAKEN
						),
						new MonthlyCalendarDayResponse(
								LocalDate.of(2026, 11, 2), 3, 2, 1, 0, 66.7, DailyCalendarBadge.HAS_MISSED
						)
				)
		);

		when(intakeStatisticsService.getMonthlyCalendar(1L, 12L, 2026, 11)).thenReturn(response);

		mockMvc.perform(get("/api/v1/profiles/12/intake-logs/calendar")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("year", "2026")
						.param("month", "11"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profileId").value(12))
				.andExpect(jsonPath("$.data.year").value(2026))
				.andExpect(jsonPath("$.data.month").value(11))
				.andExpect(jsonPath("$.data.days[0].dailyBadge").value("ALL_TAKEN"))
				.andExpect(jsonPath("$.data.days[1].adherenceRate").value(66.7))
				.andExpect(jsonPath("$.data.days[1].dailyBadge").value("HAS_MISSED"));
	}

	@Test
	@DisplayName("PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status 호출 시 일괄 변경 결과를 반환하고 빈 배열 요청은 400을 반환한다")
	void batchUpdateIntakeStatusReturns200Or400WhenInvalid() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		IntakeBatchStatusUpdateResponse batchResponse = new IntakeBatchStatusUpdateResponse(
				IntakeStatus.TAKEN,
				2,
				1,
				List.of(
						new IntakeBatchStatusItemResponse(
								1001L, IntakeStatus.PENDING, IntakeStatus.TAKEN, false, new BigDecimal("29.00"), false
						),
						new IntakeBatchStatusItemResponse(
								1002L, IntakeStatus.TAKEN, IntakeStatus.TAKEN, true, new BigDecimal("14.00"), false
						),
						new IntakeBatchStatusItemResponse(
								1003L, IntakeStatus.MISSED, IntakeStatus.TAKEN, false, new BigDecimal("8.00"), false
						)
				)
		);

		when(intakeLogService.batchUpdateIntakeStatus(eq(1L), eq(12L), any(IntakeBatchStatusUpdateRequest.class)))
				.thenReturn(batchResponse);

		mockMvc.perform(patch("/api/v1/profiles/12/intake-logs/batch-status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [1001, 1002, 1003],
								  "status": "TAKEN",
								  "actualTakenAt": "2026-11-18T08:05:12+09:00",
								  "note": "아침 약 일괄 복용"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("일괄 복약 상태가 변경되었습니다."))
				.andExpect(jsonPath("$.data.targetStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.updatedCount").value(2))
				.andExpect(jsonPath("$.data.skippedCount").value(1))
				.andExpect(jsonPath("$.data.items.length()").value(3))
				.andExpect(jsonPath("$.data.items[1].alreadyUpdated").value(true));

		mockMvc.perform(patch("/api/v1/profiles/12/intake-logs/batch-status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [],
								  "status": "TAKEN"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}
}
