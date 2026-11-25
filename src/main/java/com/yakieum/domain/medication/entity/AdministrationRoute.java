package com.yakieum.domain.medication.entity;

/**
 * 의약품 투여 경로 구분 Enum (SRS.md 5.15절 Phase 13).
 */
public enum AdministrationRoute {
	ORAL,
	TOPICAL,
	OPHTHALMIC,
	INHALATION,
	PATCH,
	OTHER;

	/**
	 * 경구 투여가 아닌 외용·점안·흡입·패치·기타 투여경로인지 판별한다.
	 */
	public boolean isNonOral() {
		return this != ORAL;
	}

	/**
	 * null-safe 비경구 투여경로 판별 헬퍼(null은 기본값 ORAL로 간주).
	 */
	public static boolean isNonOral(AdministrationRoute route) {
		return route != null && route.isNonOral();
	}
}
