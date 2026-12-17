package com.yakieum.domain.profile.dto;

import com.yakieum.domain.profile.entity.Gender;
import com.yakieum.domain.profile.entity.RelationshipType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 복용 대상자 프로필 부분 수정(PATCH) 요청 DTO이다 (API_SPEC.md 5.3절).
 *
 * <p>{@code null}로 전달된 항목은 기존 값을 유지하며, 생활 시간대 슬롯이나 미복용 유예 시간이 포함되면
 * 스케줄러 Smart Gate 캐시 무효화 이벤트 발행 대상이 된다.
 */
public record ProfileUpdateRequest(
		@Size(max = 100, message = "프로필 이름은 100자 이하여야 합니다.")
		String name,

		RelationshipType relationship,

		@PastOrPresent(message = "생년월일은 미래 날짜일 수 없습니다.")
		LocalDate birthDate,

		Gender gender,

		Boolean pregnantOrNursing,

		@Size(max = 2000, message = "알레르기 및 기저질환 메모는 2000자 이하여야 합니다.")
		String allergyMemo,

		LocalTime morningSlotTime,

		LocalTime lunchSlotTime,

		LocalTime dinnerSlotTime,

		LocalTime bedtimeSlotTime,

		@Min(value = 10, message = "미복용 판정 유예 시간은 최소 10분 이상이어야 합니다.")
		@Max(value = 1440, message = "미복용 판정 유예 시간은 최대 1440분(24시간) 이하여야 합니다.")
		Integer missedThresholdMinutes
) {
}
