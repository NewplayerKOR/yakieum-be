package com.yakieum.domain.medication.client;

import com.yakieum.domain.medication.dto.OcrExtractionResult;

/**
 * 처방전·약봉투 이미지 OCR 분석을 추상화하는 클라이언트 인터페이스이다 (SRS.md 5.14절).
 *
 * <p>{@code yakieum.ocr.provider} 설정에 따라 Gemini, OpenAI, 외부 커스텀 게이트웨이 또는
 * Mock 어댑터 중 단일 구현체가 주입된다.
 */
public interface PrescriptionOcrClient {

	/**
	 * 메모리 바이트 배열의 처방전·약봉투 이미지를 분석해 약품 후보 목록을 추출한다.
	 *
	 * @param imageBytes 업로드된 이미지의 메모리 바이트 배열(영구 저장하지 않는다)
	 * @param contentType 정규화된 이미지 MIME 타입({@code image/jpeg}, {@code image/png}, {@code image/webp})
	 * @param originalFilename 원본 업로드 파일명(진단·로깅 참고용, {@code null} 허용)
	 * @return 프로바이더 식별자와 추출된 약품 후보 목록을 담은 결과 객체
	 */
	OcrExtractionResult extract(byte[] imageBytes, String contentType, String originalFilename);
}
