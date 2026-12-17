package com.yakieum.domain.medication.entity;

/**
 * 1회 약물 복용 단위(정·캡슐·포·mL·방울·흡입·패치·도포·g·기타)를 구분하는 Enum이다.
 */
public enum DosageUnit {
	TABLET,
	CAPSULE,
	PACKET,
	ML,
	DROP,
	PUFF,
	PATCH,
	APPLY,
	GRAM,
	OTHER
}
