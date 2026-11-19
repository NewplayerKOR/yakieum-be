package com.phillog.domain.intake.controller;

import com.phillog.domain.intake.dto.DailyIntakeChecklistResponse;
import com.phillog.domain.intake.dto.IntakeBatchStatusUpdateRequest;
import com.phillog.domain.intake.dto.IntakeBatchStatusUpdateResponse;
import com.phillog.domain.intake.dto.IntakeSnoozeRequest;
import com.phillog.domain.intake.dto.IntakeSnoozeResponse;
import com.phillog.domain.intake.dto.IntakeStatusUpdateRequest;
import com.phillog.domain.intake.dto.IntakeStatusUpdateResponse;
import com.phillog.domain.intake.dto.MonthlyIntakeCalendarResponse;
import com.phillog.domain.intake.service.IntakeLogService;
import com.phillog.domain.intake.service.IntakeStatisticsService;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 일자별 복약 체크리스트 조회, 복약 상태 변경(TAKEN/SKIPPED/PENDING 롤백) 및 다시 알림(Snooze) 엔드포인트를 제공하는 컨트롤러 (API_SPEC.md 9.1~9.3절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/intake-logs")
@RequiredArgsConstructor
public class IntakeLogController {

	private final IntakeLogService intakeLogService;
	private final IntakeStatisticsService intakeStatisticsService;

	/**
	 * 일자별 복약 체크리스트 조회 (GET /api/v1/profiles/{profileId}/intake-logs?date=YYYY-MM-DD).
	 */
	@GetMapping
	public ResponseEntity<ApiResponse<DailyIntakeChecklistResponse>> getDailyChecklist(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam(value = "date", required = false)
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
	) {
		DailyIntakeChecklistResponse response = intakeLogService.getDailyChecklist(
				principal.userId(),
				profileId,
				date
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}

	/**
	 * 복약 상태 체크 및 취소 롤백 (PATCH /api/v1/profiles/{profileId}/intake-logs/{logId}/status).
	 */
	@PatchMapping("/{logId}/status")
	public ResponseEntity<ApiResponse<IntakeStatusUpdateResponse>> updateIntakeStatus(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long logId,
			@Valid @RequestBody IntakeStatusUpdateRequest request
	) {
		IntakeStatusUpdateResponse response = intakeLogService.updateIntakeStatus(
				principal.userId(),
				profileId,
				logId,
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("복약 상태가 변경되었습니다.", response));
	}

	/**
	 * 다건 복약 상태 일괄 체크 및 취소 롤백 (PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status).
	 */
	@PatchMapping("/batch-status")
	public ResponseEntity<ApiResponse<IntakeBatchStatusUpdateResponse>> batchUpdateIntakeStatus(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@Valid @RequestBody IntakeBatchStatusUpdateRequest request
	) {
		IntakeBatchStatusUpdateResponse response = intakeLogService.batchUpdateIntakeStatus(
				principal.userId(),
				profileId,
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("일괄 복약 상태가 변경되었습니다.", response));
	}

	/**
	 * 다시 알림(Snooze) 요청 (POST /api/v1/profiles/{profileId}/intake-logs/{logId}/snooze).
	 */
	@PostMapping("/{logId}/snooze")
	public ResponseEntity<ApiResponse<IntakeSnoozeResponse>> snoozeIntakeLog(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long logId,
			@Valid @RequestBody IntakeSnoozeRequest request
	) {
		IntakeSnoozeResponse response = intakeLogService.snoozeIntakeLog(
				principal.userId(),
				profileId,
				logId,
				request
		);
		String message = request.snoozeMinutes() + "분 후 다시 알림이 설정되었습니다.";
		return ResponseEntity.ok(ApiResponse.ok(message, response));
	}

	/**
	 * 월간 복약 캘린더 달성 요약 조회 (GET /api/v1/profiles/{profileId}/intake-logs/calendar?year=...&month=...).
	 */
	@GetMapping("/calendar")
	public ResponseEntity<ApiResponse<MonthlyIntakeCalendarResponse>> getMonthlyCalendar(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam("year") int year,
			@RequestParam("month") int month
	) {
		MonthlyIntakeCalendarResponse response = intakeStatisticsService.getMonthlyCalendar(
				principal.userId(),
				profileId,
				year,
				month
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}
}
