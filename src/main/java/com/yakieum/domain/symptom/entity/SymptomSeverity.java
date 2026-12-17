package com.yakieum.domain.symptom.entity;

/**
 * 복약 이상반응·증상의 심각도 단계를 정의하는 Enum이다 (SRS.md 5.12.4절).
 * 경증({@link #MILD}), 중등도({@link #MODERATE}), 중증({@link #SEVERE})의 3단계로 구분한다.
 */
public enum SymptomSeverity {
	MILD,
	MODERATE,
	SEVERE
}
