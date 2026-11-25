package com.yakieum.domain.medication.client;

import com.yakieum.domain.medication.dto.OcrExtractionResult;

/**
 * 처방전·약봉투 이미지 OCR 분석 추상화 인터페이스 (SRS.md 5.14절).
 */
public interface PrescriptionOcrClient {

	/**
	 * 메모리 바이트 배열의 처방전·약봉투 이미지를 분석해 약품 후보 목록을 추출한다.
	 */
	OcrExtractionResult extract(byte[] imageBytes, String contentType, String originalFilename);
}
