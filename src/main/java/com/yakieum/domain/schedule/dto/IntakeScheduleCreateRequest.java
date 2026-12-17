package com.yakieum.domain.schedule.dto;

import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 하이브리드 복약 스케줄 단건 등록 요청 DTO이다 (API_SPEC.md 8.1절).
 *
 * <p>{@code scheduleType}별 필수 입력 조합({@code TIME_SLOT}은 {@code timeSlot}, {@code EXACT_TIME}은
 * {@code customPlannedTime}, {@code INTERVAL_HOURS}는 {@code customPlannedTime}과 1~24시간 {@code intervalHours})과
 * 복용 기간 역전 여부는 서비스 계층의 {@code ScheduleTimeCalculator}에서 검증한다.
 * {@code daysOfWeek}가 {@code null}이면 전체 요일, {@code alarmEnabled}가 {@code null}이면 {@code true}를 기본 적용한다.
 */
public record IntakeScheduleCreateRequest(
		@NotNull(message = "대상 약물 ID는 필수입니다.")
		Long medicationId,

		@NotNull(message = "스케줄 유형은 필수입니다.")
		ScheduleType scheduleType,

		TimeSlot timeSlot,

		MealTiming mealTiming,

		LocalTime customPlannedTime,

		Integer intervalHours,

		List<String> daysOfWeek,

		@NotNull(message = "복용 시작일은 필수입니다.")
		LocalDate startDate,

		LocalDate endDate,

		Boolean alarmEnabled
) {
}
