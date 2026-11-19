package com.phillog.domain.medication.service;

import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.service.DrugSafetyWarningEvaluator;
import com.phillog.domain.drug.service.DrugService;
import com.phillog.domain.medication.client.PrescriptionOcrClient;
import com.phillog.domain.medication.dto.MedicationDurCheckRequest;
import com.phillog.domain.medication.dto.MedicationDurCheckResponse;
import com.phillog.domain.medication.dto.OcrExtractedMedication;
import com.phillog.domain.medication.dto.OcrExtractionResult;
import com.phillog.domain.medication.dto.OcrMatchedDrugResponse;
import com.phillog.domain.medication.dto.PrescriptionOcrDraftItemResponse;
import com.phillog.domain.medication.dto.PrescriptionOcrDraftResponse;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 처방전·약봉투 이미지 OCR 초안 생성, 식약처 의약품 자동 매칭 및 DUR 사전 점검 서비스 (SRS.md 5.14절, API_SPEC.md 14.4절).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MedicationOcrService {

	private static final long MAX_IMAGE_SIZE_BYTES = 10L * 1024L * 1024L;
	private static final int MAX_DUR_CHECK_ITEMS = 20;
	private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
			"image/jpeg",
			"image/png",
			"image/webp"
	);

	private final ProfileAccessValidator profileAccessValidator;
	private final PrescriptionOcrClient prescriptionOcrClient;
	private final DrugService drugService;
	private final MedicationService medicationService;

	/**
	 * 처방전·약봉투 이미지를 메모리에서 OCR 분석한 뒤 식약처 매칭 및 일괄 DUR 사전 점검 초안을 반환한다.
	 * 외부 OCR/공공데이터 호출 구간에서 DB 커넥션을 점유하지 않도록 상위 트랜잭션을 열지 않는다.
	 */
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public PrescriptionOcrDraftResponse createOcrDraft(
			Long userId,
			Long profileId,
			MultipartFile file
	) {
		profileAccessValidator.validateEditorOrAbove(profileId, userId);

		String normalizedContentType = validateImageFile(file);
		byte[] imageBytes = readBytesInMemory(file);

		OcrExtractionResult extractionResult = prescriptionOcrClient.extract(
				imageBytes,
				normalizedContentType,
				file.getOriginalFilename()
		);
		List<OcrExtractedMedication> extractedItems =
				(extractionResult == null || extractionResult.items() == null)
						? List.of()
						: extractionResult.items();
		String provider = (extractionResult == null || extractionResult.provider() == null)
				? "MOCK"
				: extractionResult.provider();

		List<PrescriptionOcrDraftItemResponse> draftItems = new ArrayList<>(extractedItems.size());
		Set<String> matchedItemSeqs = new LinkedHashSet<>();

		for (OcrExtractedMedication extracted : extractedItems) {
			if (extracted == null) {
				continue;
			}
			OcrMatchedDrugResponse matchedDrug = matchDrugByName(extracted.rawMedicationName());
			if (matchedDrug != null
					&& matchedDrug.itemSeq() != null
					&& !matchedDrug.itemSeq().isBlank()
					&& matchedItemSeqs.size() < MAX_DUR_CHECK_ITEMS) {
				matchedItemSeqs.add(matchedDrug.itemSeq().trim());
			}
			draftItems.add(new PrescriptionOcrDraftItemResponse(
					extracted.rawMedicationName(),
					extracted.dosageAmount(),
					extracted.dosageUnit(),
					extracted.dailyDoseCount(),
					extracted.durationDays(),
					extracted.suggestedTimeSlots() == null ? List.of() : extracted.suggestedTimeSlots(),
					extracted.confidence(),
					matchedDrug
			));
		}

		MedicationDurCheckResponse durCheck = runAutoDurCheck(userId, profileId, List.copyOf(matchedItemSeqs));
		return new PrescriptionOcrDraftResponse(provider, List.copyOf(draftItems), durCheck);
	}

	private String validateImageFile(MultipartFile file) {
		if (file == null || file.isEmpty() || file.getSize() <= 0 || file.getSize() > MAX_IMAGE_SIZE_BYTES) {
			throw new BusinessException(ErrorCode.OCR_INVALID_IMAGE);
		}
		String rawContentType = file.getContentType();
		if (rawContentType == null || rawContentType.isBlank()) {
			throw new BusinessException(ErrorCode.OCR_INVALID_IMAGE);
		}
		String normalized = rawContentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
		if (!ALLOWED_MIME_TYPES.contains(normalized)) {
			throw new BusinessException(ErrorCode.OCR_INVALID_IMAGE);
		}
		return normalized;
	}

	private byte[] readBytesInMemory(MultipartFile file) {
		try {
			byte[] bytes = file.getBytes();
			if (bytes == null || bytes.length == 0 || bytes.length > MAX_IMAGE_SIZE_BYTES) {
				throw new BusinessException(ErrorCode.OCR_INVALID_IMAGE);
			}
			return bytes;
		} catch (IOException ex) {
			throw new BusinessException(ErrorCode.OCR_INVALID_IMAGE);
		}
	}

	private OcrMatchedDrugResponse matchDrugByName(String rawMedicationName) {
		if (rawMedicationName == null || rawMedicationName.isBlank()) {
			return null;
		}
		String keyword = extractSearchKeyword(rawMedicationName);
		if (keyword.isBlank()) {
			return null;
		}
		try {
			PageResponse<DrugSearchItemResponse> searchResult = drugService.searchDrugs(
					keyword,
					"ALL",
					false,
					0,
					1
			);
			if (searchResult == null || searchResult.content() == null || searchResult.content().isEmpty()) {
				return null;
			}
			return OcrMatchedDrugResponse.from(searchResult.content().getFirst());
		} catch (BusinessException ex) {
			log.warn("OCR 추출 약품의 식약처 검색 매칭을 건너뜁니다(keyword={}): {}", keyword, ex.getMessage());
			return null;
		}
	}

	private String extractSearchKeyword(String rawMedicationName) {
		String trimmed = rawMedicationName.trim();
		String firstToken = trimmed.split("\\s+")[0];
		return firstToken.length() >= 2 ? firstToken : trimmed;
	}

	private MedicationDurCheckResponse runAutoDurCheck(
			Long userId,
			Long profileId,
			List<String> matchedItemSeqs
	) {
		if (matchedItemSeqs.isEmpty()) {
			return new MedicationDurCheckResponse(
					profileId,
					0,
					0,
					false,
					false,
					DrugSafetyWarningEvaluator.DEFAULT_CONSULTATION_NOTICE,
					List.of(),
					List.of()
			);
		}
		return medicationService.checkDurSafety(
				userId,
				profileId,
				new MedicationDurCheckRequest(matchedItemSeqs, true)
		);
	}
}
