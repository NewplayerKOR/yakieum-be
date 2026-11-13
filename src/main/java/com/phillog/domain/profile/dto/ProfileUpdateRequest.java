package com.phillog.domain.profile.dto;

import com.phillog.domain.profile.entity.Gender;
import com.phillog.domain.profile.entity.RelationshipType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 복용 대상자 프로필 부분 수정(PATCH) 요청 DTO (API_SPEC.md 5.3절).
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
