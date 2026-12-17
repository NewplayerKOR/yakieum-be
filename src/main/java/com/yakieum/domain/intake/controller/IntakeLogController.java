package com.yakieum.domain.intake.controller;

import com.yakieum.domain.intake.dto.DailyIntakeChecklistResponse;
import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateResponse;
import com.yakieum.domain.intake.dto.IntakeSnoozeRequest;
import com.yakieum.domain.intake.dto.IntakeSnoozeResponse;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateResponse;
import com.yakieum.domain.intake.dto.MonthlyIntakeCalendarResponse;
import com.yakieum.domain.intake.service.IntakeLogService;
import com.yakieum.domain.intake.service.IntakeStatisticsService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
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
 * 일자별 복약 체크리스트 조회, 단건·다건 복약 상태 변경({@code TAKEN}/{@code SKIPPED}/{@code PENDING} 롤백),
 * 다시 알림(Snooze) 및 월간 캘린더 엔드포인트를 제공하는 컨트롤러이다 (API_SPEC.md 9.1~9.4절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/intake-logs")
@RequiredArgsConstructor
public class IntakeLogController {

	private final IntakeLogService intakeLogService;
	private final IntakeStatisticsService intakeStatisticsService;

	/**
	 * VIEWER 이상 권한으로 특정 일자(생략 시 프로필 소유자 타임존 기준 오늘)의 복약 체크리스트를 조회한다
	 * ({@code GET /api/v1/profiles/{profileId}/intake-logs?date=YYYY-MM-DD}).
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
	 * EDITOR 이상 권한으로 단건 복약 상태를 변경({@code TAKEN}/{@code SKIPPED})하거나 체크 취소({@code PENDING} 롤백)한다
	 * ({@code PATCH /api/v1/profiles/{profileId}/intake-logs/{logId}/status}).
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
	 * EDITOR 이상 권한으로 1~30건의 복약 상태를 단일 트랜잭션으로 일괄 변경한다
	 * ({@code PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status}).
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
	 * EDITOR 이상 권한으로 복약 기록에 다시 알림(Snooze: 10분/30분, 최대 3회)을 설정한다
	 * ({@code POST /api/v1/profiles/{profileId}/intake-logs/{logId}/snooze}).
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
	 * VIEWER 이상 권한으로 지정 연·월의 일자별 복약 달성 요약(캘린더)을 조회한다
	 * ({@code GET /api/v1/profiles/{profileId}/intake-logs/calendar?year=...&month=...}).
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
