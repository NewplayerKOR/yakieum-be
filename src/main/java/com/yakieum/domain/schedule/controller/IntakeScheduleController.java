package com.yakieum.domain.schedule.controller;

import com.yakieum.domain.schedule.dto.IntakeScheduleBatchCreateRequest;
import com.yakieum.domain.schedule.dto.IntakeScheduleBatchCreateResponse;
import com.yakieum.domain.schedule.dto.IntakeScheduleCreateRequest;
import com.yakieum.domain.schedule.dto.IntakeScheduleResponse;
import com.yakieum.domain.schedule.dto.IntakeScheduleUpdateRequest;
import com.yakieum.domain.schedule.service.IntakeScheduleService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 하이브리드 복약 스케줄(IntakeSchedule)의 단건·일괄 등록, 조회, 부분 수정, 비활성화 REST 엔드포인트를 제공하는 컨트롤러이다 (API_SPEC.md 8.1~8.3절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/schedules")
@RequiredArgsConstructor
public class IntakeScheduleController {

	private final IntakeScheduleService intakeScheduleService;

	/**
	 * 하이브리드 복약 스케줄을 단건 등록하고 201 Created로 응답한다 (POST /api/v1/profiles/{profileId}/schedules).
	 */
	@PostMapping
	public ResponseEntity<ApiResponse<IntakeScheduleResponse>> createSchedule(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@Valid @RequestBody IntakeScheduleCreateRequest request
	) {
		IntakeScheduleResponse response = intakeScheduleService.createSchedule(
				principal.userId(),
				profileId,
				request
		);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok("복약 스케줄이 등록되었습니다.", response));
	}

	/**
	 * 복수 시간대·다건 복약 스케줄을 단일 트랜잭션으로 일괄 등록하고 201 Created로 응답한다 (POST /api/v1/profiles/{profileId}/schedules/batch).
	 */
	@PostMapping("/batch")
	public ResponseEntity<ApiResponse<IntakeScheduleBatchCreateResponse>> createSchedulesBatch(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@Valid @RequestBody IntakeScheduleBatchCreateRequest request
	) {
		IntakeScheduleBatchCreateResponse response = intakeScheduleService.createSchedulesBatch(
				principal.userId(),
				profileId,
				request
		);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok("복약 스케줄 " + response.createdCount() + "건이 일괄 등록되었습니다.", response));
	}

	/**
	 * 프로필별 복약 스케줄 목록을 활성 여부(activeOnly) 및 약물 ID(medicationId) 조건으로 조회한다 (GET /api/v1/profiles/{profileId}/schedules).
	 */
	@GetMapping
	public ResponseEntity<ApiResponse<List<IntakeScheduleResponse>>> getSchedules(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam(value = "activeOnly", defaultValue = "true") boolean activeOnly,
			@RequestParam(value = "medicationId", required = false) Long medicationId
	) {
		List<IntakeScheduleResponse> responses = intakeScheduleService.getSchedules(
				principal.userId(),
				profileId,
				activeOnly,
				medicationId
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", responses));
	}

	/**
	 * 복약 스케줄 설정을 부분 수정하고 당일 미체크 로그를 동기화한다 (PATCH /api/v1/profiles/{profileId}/schedules/{scheduleId}).
	 */
	@PatchMapping("/{scheduleId}")
	public ResponseEntity<ApiResponse<IntakeScheduleResponse>> updateSchedule(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long scheduleId,
			@Valid @RequestBody IntakeScheduleUpdateRequest request
	) {
		IntakeScheduleResponse response = intakeScheduleService.updateSchedule(
				principal.userId(),
				profileId,
				scheduleId,
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("복약 스케줄이 수정되었습니다.", response));
	}

	/**
	 * 복약 스케줄을 소프트 삭제(비활성화)하고 당일 미체크 로그를 정리한다 (DELETE /api/v1/profiles/{profileId}/schedules/{scheduleId}).
	 */
	@DeleteMapping("/{scheduleId}")
	public ResponseEntity<ApiResponse<Void>> deactivateSchedule(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long scheduleId
	) {
		intakeScheduleService.deactivateSchedule(
				principal.userId(),
				profileId,
				scheduleId
		);
		return ResponseEntity.ok(ApiResponse.ok("복약 스케줄이 비활성화되었습니다.", null));
	}
}
