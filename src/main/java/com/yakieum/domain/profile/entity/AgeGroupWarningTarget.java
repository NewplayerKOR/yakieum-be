package com.yakieum.domain.profile.entity;

import java.time.LocalDate;
import java.time.Period;

/**
 * 생년월일 기준 만 나이를 산출해 연령대별 의약품 안전성 주의 대상을 판정하는 Enum이다 (API_SPEC.md 5.1절).
 *
 * <p>프로필 조회 응답의 연령대 표기뿐 아니라 {@code DrugSafetyWarningEvaluator}에서
 * DUR 특정연령대금기·노인주의 및 의약품 주의사항 경고를 평가하는 기준으로 연계된다.
 */
public enum AgeGroupWarningTarget {
	/**
	 * 만 12세 미만 영유아·소아를 나타낸다. 소아 특정연령대금기 DUR 및 소아 복용 주의사항 경고 평가 대상이다.
	 */
	CHILD,

	/**
	 * 만 65세 이상 고령자를 나타낸다. 노인주의 DUR, 고령자 특정연령대금기 및 고령자 복용 주의사항 경고 평가 대상이다.
	 */
	SENIOR,

	/**
	 * 만 12세 이상 만 65세 미만 일반 성인을 나타낸다. 소아·고령자 전용 연령대 경고를 발생시키지 않는다.
	 */
	ADULT,

	/**
	 * 생년월일이 입력되지 않아 연령대 주의 대상을 판정할 수 없는 상태를 나타낸다.
	 */
	UNKNOWN;

	// 소아 주의 대상 판정 상한(만 12세 미만)과 고령자 주의 대상 판정 하한(만 65세 이상) 기준값이다.
	public static final int CHILD_MAX_AGE_EXCLUSIVE = 12;
	public static final int SENIOR_MIN_AGE_INCLUSIVE = 65;

	/**
	 * 기준일(today) 대비 만 나이를 계산한다.
	 *
	 * @param birthDate 복용 대상자 생년월일(null 허용)
	 * @param today 나이 계산 기준일(null 허용)
	 * @return 계산된 만 나이(입력이 null이면 null, 미래 생년월일이 들어오면 음수 대신 0을 반환한다)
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
	 * 생년월일과 기준일(today)로부터 만 나이를 계산해 연령대 주의 대상을 판정한다.
	 *
	 * @param birthDate 복용 대상자 생년월일(null이면 {@link #UNKNOWN} 반환)
	 * @param today 판정 기준일
	 * @return 만 12세 미만은 {@link #CHILD}, 만 65세 이상은 {@link #SENIOR}, 그 외는 {@link #ADULT}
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
