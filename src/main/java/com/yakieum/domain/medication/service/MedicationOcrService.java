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
 * 처방전·약봉투 이미지 OCR 초안 생성, 식약처 의약품 자동 매칭 및 일괄 DUR 사전 점검을 담당하는 서비스이다 (SRS.md 5.14절, API_SPEC.md 14.4절).
 *
 * <p>개인 의료정보가 담긴 처방전 이미지는 디스크·DB·외부 스토리지에 저장하지 않고 메모리 바이트 배열로만
 * 분석한 뒤 즉시 폐기한다. 외부 Vision API 및 식약처 검색 호출 구간에서 DB 커넥션 풀을 점유하지 않도록
 * 트랜잭션 바깥({@code Propagation.NOT_SUPPORTED})에서 실행한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MedicationOcrService {

	private static final long MAX_IMAGE_SIZE_BYTES = 10L * 1024L * 1024L;
	// MedicationService.checkDurSafety 단건 요청 상한(20건)에 맞춰 자동 DUR 점검 대상을 제한한다.
	private static final int MAX_DUR_CHECK_ITEMS = 20;
	private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
			"image/jpeg",
			"image/png",
			"image/webp"
	);
	// OCR 추출 약품명에서 검색 매칭률을 낮추는 구분자, 괄호 부가 설명, 함량·단위 토큰을 단계적으로 제거하는 정규식이다.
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
	 *
	 * <p>외부 OCR 및 식약처 API 호출 구간에서 DB 커넥션 풀을 점유하지 않도록 상위 트랜잭션을 열지 않는다.
	 *
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @param profileId 약물을 등록할 대상 프로필 ID
	 * @param file 업로드된 처방전·약봉투 이미지(JPEG/PNG/WebP, 10MB 이하)
	 * @return OCR 프로바이더명, 추출·매칭된 약품 초안 목록, 자동 DUR 사전 점검 결과를 담은 응답 DTO
	 * @throws BusinessException 편집 권한이 없거나 이미지 크기·MIME 타입이 유효하지 않거나 외부 OCR 호출이 실패하면 예외를 발생시킨다.
	 */
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public PrescriptionOcrDraftResponse createOcrDraft(
			Long userId,
			Long profileId,
			MultipartFile file
	) {
		// 1. 프로필 편집 권한을 검증하고 업로드 이미지의 크기(10MB 이하)·허용 MIME 타입을 검사해 메모리에 적재한다.
		profileAccessValidator.validateEditorOrAbove(profileId, userId);

		String normalizedContentType = validateImageFile(file);
		byte[] imageBytes = readBytesInMemory(file);

		// 2. DB 트랜잭션 바깥에서 구성된 Vision OCR 어댑터를 호출해 약품 후보 목록을 추출한다.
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

		// 3. 추출 약품명별로 로컬·식약처 3단계 폴백 매칭을 수행하고 DUR 점검 대상 품목기준코드를 최대 20건 수집한다.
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

		// 4. 매칭된 품목기준코드와 기존 활성 약물 간 일괄 DUR 사전 점검을 실행해 초안 응답을 완성한다.
		MedicationDurCheckResponse durCheck = runAutoDurCheck(userId, profileId, List.copyOf(matchedItemSeqs));
		return new PrescriptionOcrDraftResponse(provider, List.copyOf(draftItems), durCheck);
	}

	// 업로드 파일의 존재 여부, 10MB 크기 제한, Content-Type 파라미터 제거 후 허용 MIME 화이트리스트를 검증한다.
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

	// 이미지를 디스크에 저장하지 않고 메모리에 적재하며, 메타데이터와 실제 바이트 크기가 다를 수 있어 길이를 재검증한다.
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

	// 정규화 후보 문자열을 순차 검색해 최초 최상위 1건을 매칭하며, 개별 검색 실패가 전체 OCR 초안 생성을 중단하지 않도록 예외를 흡수한다.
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
	 *
	 * <ul>
	 *   <li>1차: 특수 구분자를 공백으로 치환해 정규화한 전체 문자열을 사용한다.</li>
	 *   <li>2차: 괄호 구문과 함량·단위 토큰을 제거한 핵심 품목명을 사용한다.</li>
	 *   <li>3차: 정규화된 문자열의 첫 의미 토큰(2자 이상)을 사용한다.</li>
	 * </ul>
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

	// 매칭 품목이 없으면 외부 조회 없이 기본 상담 안내 응답을 반환하고, 1건 이상이면 기존 활성 약물 포함 DUR 사전 점검을 실행한다.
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
