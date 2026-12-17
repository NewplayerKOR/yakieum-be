package com.yakieum.domain.medication.entity;

/**
 * 의약품 투여 경로를 구분하는 Enum이다 (SRS.md 5.15절).
 *
 * <p>기본값인 경구 투여({@link #ORAL})와 외용·점안·흡입·패치·기타 비경구 투여 경로를 구분해
 * 복용 안내 및 복약 관리 UI 분기에 활용한다.
 */
public enum AdministrationRoute {
	ORAL,
	TOPICAL,
	OPHTHALMIC,
	INHALATION,
	PATCH,
	OTHER;

	/**
	 * 경구 투여({@link #ORAL})가 아닌 외용·점안·흡입·패치·기타 비경구 투여경로인지 판별한다.
	 */
	public boolean isNonOral() {
		return this != ORAL;
	}

	/**
	 * {@code null}-safe 비경구 투여경로 판별 헬퍼이다({@code null}은 기본값 {@link #ORAL}로 간주해 {@code false}를 반환한다).
	 */
	public static boolean isNonOral(AdministrationRoute route) {
		return route != null && route.isNonOral();
	}
}
