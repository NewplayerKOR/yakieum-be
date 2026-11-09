package com.phillog.domain.drug.dto;

/**
 * 프로필 연령대 및 알레르기·기저질환 메모 기반 맞춤형 의약품 주의 배지 응답 DTO (API_SPEC.md 6.2, 7.1절).
 */
public record DrugWarningResponse(
		String type,
		String target,
		String message
) {
}
