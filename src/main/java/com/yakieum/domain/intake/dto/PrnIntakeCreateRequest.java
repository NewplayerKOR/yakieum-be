package com.yakieum.domain.intake.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 필요시 복용(PRN) 기록 생성 요청 DTO이다 (API_SPEC.md 12.1절).
 *
 * <p>{@code dosageAmount}를 생략({@code null})하면 대상 약물의 기본 1회 복용량을, {@code takenAt}을 생략하면
 * 프로필 소유자 타임존 기준 현재 시각을 사용한다.
 * {@code force}가 {@code true}이면 최소 복용 간격·1일 최대 횟수 안전 가드 위반 시에도 예외를 발생시키지 않고
 * {@code safetyOverride=true}로 강제 기록한다.
 */
public record PrnIntakeCreateRequest(
		@NotNull(message = "대상 약물 ID는 필수입니다.")
		Long medicationId,

		@DecimalMin(value = "0.01", message = "복용량은 0보다 커야 합니다.")
		BigDecimal dosageAmount,

		OffsetDateTime takenAt,

		@Size(max = 500, message = "복용 메모는 500자 이하여야 합니다.")
		String note,

		Boolean force
) {
}
