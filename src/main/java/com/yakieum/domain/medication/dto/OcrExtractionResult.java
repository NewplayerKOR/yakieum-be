package com.yakieum.domain.medication.dto;

import java.util.List;

/**
 * OCR 클라이언트 어댑터가 반환하는 프로바이더 식별자와 추출 약품 후보 목록 래퍼 DTO이다.
 */
public record OcrExtractionResult(
		String provider,
		List<OcrExtractedMedication> items
) {
}
