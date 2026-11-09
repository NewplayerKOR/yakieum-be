package com.phillog.domain.profile.entity;

import java.time.LocalDate;
import java.time.Period;

/**
 * 생년월일 기준 연령대 약물 주의 대상 구분 Enum (API_SPEC.md 5.1절).
 */
public enum AgeGroupWarningTarget {
	/**
	 * 만 12세 미만 영유아·소아.
	 */
	CHILD,

	/**
	 * 만 65세 이상 고령자.
	 */
	SENIOR,

	/**
	 * 만 12세 이상 ~ 만 65세 미만 일반 성인.
	 */
	ADULT,

	/**
	 * 생년월일 미입력 상태.
	 */
	UNKNOWN;

	public static final int CHILD_MAX_AGE_EXCLUSIVE = 12;
	public static final int SENIOR_MIN_AGE_INCLUSIVE = 65;

	/**
	 * 기준일(today) 대비 만 나이를 계산한다. 생년월일이 없거나 미래 날짜이면 null 또는 0을 반환한다.
	 */
	public static Integer calculateAge(LocalDate birthDate, LocalDate today) {
		if (birthDate == null || today == null) {
			return null;
		}
		if (birthDate.isAfter(today)) {
			return 0;
		}
		return Period.between(birthDate, today).getYears();
	}

	/**
	 * 생년월일과 기준일(today)로부터 연령대 주의 대상을 판정한다.
	 */
	public static AgeGroupWarningTarget fromBirthDate(LocalDate birthDate, LocalDate today) {
		Integer age = calculateAge(birthDate, today);
		if (age == null) {
			return UNKNOWN;
		}
		if (age < CHILD_MAX_AGE_EXCLUSIVE) {
			return CHILD;
		}
		if (age >= SENIOR_MIN_AGE_INCLUSIVE) {
			return SENIOR;
		}
		return ADULT;
	}
}
