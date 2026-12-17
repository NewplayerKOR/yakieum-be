package com.yakieum.domain.profile.dto;

import com.yakieum.domain.profile.entity.Gender;
import com.yakieum.domain.profile.entity.RelationshipType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 복용 대상자 프로필 생성 요청 DTO이다 (API_SPEC.md 5.1절).
 *
 * <p>필수 항목({@code name}, {@code relationship}) 외의 생활 시간대 슬롯과 미복용 유예 시간은 생략할 수 있으며,
 * 미입력 시 {@code Profile} 엔티티의 도메인 기본값을 적용한다.
 */
public record ProfileCreateRequest(
		@NotBlank(message = "프로필 이름은 필수입니다.")
		@Size(max = 100, message = "프로필 이름은 100자 이하여야 합니다.")
		String name,

		@NotNull(message = "가족/보호 관계 구분은 필수입니다.")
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
