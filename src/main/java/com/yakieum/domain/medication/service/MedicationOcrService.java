package com.yakieum.domain.medication.service;

import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.domain.drug.service.DrugSafetyWarningEvaluator;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.domain.medication.client.PrescriptionOcrClient;
import com.yakieum.domain.medication.dto.MedicationDurCheckRequest;
import com.yakieum.domain.medication.dto.MedicationDurCheckResponse;
import com.yakieum.domain.medication.dto.OcrExtractedMedication;
import com.yakieum.domain.medication.dto.OcrExtractionResult;
import com.yakieum.domain.medication.dto.OcrMatchedDrugResponse;
import com.yakieum.domain.medication.dto.PrescriptionOcrDraftItemResponse;
import com.yakieum.domain.medication.dto.PrescriptionOcrDraftResponse;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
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
	private static final Pattern SPECIAL_SEPARATOR_PATTERN = Pattern.compile("[_/\\\\\\-\u00b7,]+");
	private static final Pattern BRACKET_CONTENT_PATTERN = Pattern.compile("\\([^)]*\\)|\\[[^\\]]*\\]");
	private static final Pattern DOSAGE_TOKEN_PATTERN = Pattern.compile(
			"(?i)(?:^|\\s)\\d+(?:\\.\\d+)?\\s*(?:mg|mcg|ug|\u00b5g|g|ml|%|iu|밀리그람|밀리그램|그람|그램|마이크로그램|밀리리터)(?=\\s|$)"
	);
	private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");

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
		List<String> candidates = buildSearchCandidates(rawMedicationName);
		if (candidates.isEmpty()) {
			return null;
		}
		for (String candidate : candidates) {
			try {
				PageResponse<DrugSearchItemResponse> searchResult = drugService.searchDrugs(
						candidate,
						"ALL",
						false,
						0,
						1
				);
				if (searchResult != null && searchResult.content() != null && !searchResult.content().isEmpty()) {
					return OcrMatchedDrugResponse.from(searchResult.content().getFirst());
				}
			} catch (BusinessException ex) {
				log.warn("OCR 추출 약품의 식약처 검색 매칭을 건너뜁니다(keyword={}): {}", candidate, ex.getMessage());
				return null;
			}
		}
		return null;
	}

	/**
	 * OCR 추출 원문 약물명을 특수 구분자 정규화 후 3단계 폴백 후보 목록(중복 제거)으로 변환한다 (SRS.md 5.15절).
	 * 1차: 특수 구분자 공백 치환 정규화 전체 문자열
	 * 2차: 괄호 구문 및 함량·단위 토큰 제거 핵심 품목명
	 * 3차: 정규화 첫 의미 토큰(2자 이상)
	 */
	List<String> buildSearchCandidates(String rawMedicationName) {
		if (rawMedicationName == null || rawMedicationName.isBlank()) {
			return List.of();
		}
		String normalized = collapseSpaces(SPECIAL_SEPARATOR_PATTERN.matcher(rawMedicationName).replaceAll(" "));
		if (normalized.isEmpty()) {
			return List.of();
		}

		Set<String> candidates = new LinkedHashSet<>();
		candidates.add(normalized);

		String withoutBrackets = BRACKET_CONTENT_PATTERN.matcher(normalized).replaceAll(" ");
		String coreName = collapseSpaces(DOSAGE_TOKEN_PATTERN.matcher(withoutBrackets).replaceAll(" "));
		if (!coreName.isEmpty()) {
			candidates.add(coreName);
		}

		String firstToken = normalized.split(" ")[0];
		if (firstToken.length() >= 2) {
			candidates.add(firstToken);
		}
		return List.copyOf(candidates);
	}

	private String collapseSpaces(String text) {
		if (text == null) {
			return "";
		}
		return WHITESPACE_PATTERN.matcher(text).replaceAll(" ").trim();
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
