package com.yakieum.domain.medication.dto;

import java.util.List;

/**
 * OCR 클라이언트 추출 결과 래퍼.
 */
public record OcrExtractionResult(
		String provider,
		List<OcrExtractedMedication> items
) {
}
