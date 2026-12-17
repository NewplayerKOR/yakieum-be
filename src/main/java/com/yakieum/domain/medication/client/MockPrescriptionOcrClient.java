package com.yakieum.domain.medication.client;

import com.yakieum.domain.medication.dto.OcrExtractedMedication;
import com.yakieum.domain.medication.dto.OcrExtractionResult;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.schedule.entity.TimeSlot;
import java.math.BigDecimal;
import java.util.List;
import lombok.extern.slf4j.Slf4j;

/**
 * 로컬·테스트 및 외부 Vision API 미설정 환경에서 처방전 OCR 추출을 대체하는 기본 Mock 어댑터이다.
 *
 * <p>업로드된 이미지 바이트는 디스크·DB에 저장하지 않고 메타데이터만 기록한 뒤 즉시 폐기하며,
 * 파이프라인 연동 확인용 고정 샘플 약품 초안을 반환한다.
 */
@Slf4j
public class MockPrescriptionOcrClient implements PrescriptionOcrClient {

	private static final String PROVIDER_MOCK = "MOCK";

	@Override
	public OcrExtractionResult extract(byte[] imageBytes, String contentType, String originalFilename) {
		log.info(
				"[MockPrescriptionOcr] contentType={} sizeBytes={}",
				contentType,
				imageBytes == null ? 0 : imageBytes.length
		);
		List<OcrExtractedMedication> items = List.of(
				new OcrExtractedMedication(
						"타이레놀정 500mg",
						new BigDecimal("1.00"),
						DosageUnit.TABLET,
						3,
						3,
						List.of(TimeSlot.MORNING, TimeSlot.LUNCH, TimeSlot.DINNER),
						0.94
				)
		);
		return new OcrExtractionResult(PROVIDER_MOCK, items);
	}
}
