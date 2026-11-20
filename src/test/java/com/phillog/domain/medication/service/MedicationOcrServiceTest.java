package com.phillog.domain.medication.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.entity.DrugDataSource;
import com.phillog.domain.drug.service.DrugService;
import com.phillog.domain.medication.client.MockPrescriptionOcrClient;
import com.phillog.domain.medication.client.PrescriptionOcrClient;
import com.phillog.domain.medication.dto.MedicationDurCheckRequest;
import com.phillog.domain.medication.dto.MedicationDurCheckResponse;
import com.phillog.domain.medication.dto.OcrExtractedMedication;
import com.phillog.domain.medication.dto.OcrExtractionResult;
import com.phillog.domain.medication.dto.PrescriptionOcrDraftResponse;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

/**
 * MedicationOcrService 단위 테스트 (이미지 MIME/빈파일/10MB 검증, 외부 장애 502, 식약처 매칭+DUR 점검, VIEWER 403 차단).
 */
@ExtendWith(MockitoExtension.class)
class MedicationOcrServiceTest {

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@Mock
	private DrugService drugService;

	@Mock
	private MedicationService medicationService;

	private MedicationOcrService medicationOcrService;

	@BeforeEach
	void setUp() {
		this.medicationOcrService = new MedicationOcrService(
				profileAccessValidator,
				new MockPrescriptionOcrClient(),
				drugService,
				medicationService
		);
	}

	@Test
	@DisplayName("빈 파일·비허용 MIME·10MB 초과 이미지 업로드 시 400 OCR_INVALID_IMAGE를 반환한다")
	void createOcrDraftRejectsInvalidImages() {
		MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.jpg", "image/jpeg", new byte[0]);
		assertThatThrownBy(() -> medicationOcrService.createOcrDraft(1L, 10L, emptyFile))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.OCR_INVALID_IMAGE);

		MockMultipartFile pdfFile = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{1, 2, 3});
		assertThatThrownBy(() -> medicationOcrService.createOcrDraft(1L, 10L, pdfFile))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.OCR_INVALID_IMAGE);

		MultipartFile oversizedFile = mock(MultipartFile.class);
		when(oversizedFile.isEmpty()).thenReturn(false);
		when(oversizedFile.getSize()).thenReturn(10L * 1024L * 1024L + 1L);
		assertThatThrownBy(() -> medicationOcrService.createOcrDraft(1L, 10L, oversizedFile))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.OCR_INVALID_IMAGE);
	}

	@Test
	@DisplayName("VIEWER 권한자가 OCR 초안 생성 요청 시 403 PROFILE_ACCESS_DENIED로 차단된다")
	void createOcrDraftBlocksViewerRole() {
		doThrow(new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED))
				.when(profileAccessValidator).validateEditorOrAbove(10L, 2L);
		MockMultipartFile validFile = new MockMultipartFile("file", "rx.png", "image/png", new byte[]{1, 2, 3});

		assertThatThrownBy(() -> medicationOcrService.createOcrDraft(2L, 10L, validFile))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.PROFILE_ACCESS_DENIED);
	}

	@Test
	@DisplayName("외부 OCR 클라이언트 장애 시 502 OCR_EXTERNAL_API_ERROR를 전파한다")
	void createOcrDraftPropagatesExternalOcrError() {
		PrescriptionOcrClient failingClient = mock(PrescriptionOcrClient.class);
		when(failingClient.extract(any(), anyString(), any()))
				.thenThrow(new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR));
		MedicationOcrService service = new MedicationOcrService(
				profileAccessValidator,
				failingClient,
				drugService,
				medicationService
		);
		MockMultipartFile validFile = new MockMultipartFile("file", "rx.webp", "image/webp", new byte[]{1, 2, 3});

		assertThatThrownBy(() -> service.createOcrDraft(1L, 10L, validFile))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.OCR_EXTERNAL_API_ERROR);
	}

	@Test
	@DisplayName("허용 이미지 업로드 시 추출 약품을 식약처 검색 매칭하고 매칭 itemSeq로 DUR 자동 점검을 수행한다")
	void createOcrDraftMatchesDrugsAndRunsDurCheck() {
		MockMultipartFile validFile = new MockMultipartFile("file", "rx.jpg", "image/jpeg", new byte[]{10, 20, 30});
		DrugSearchItemResponse matchedDrug = new DrugSearchItemResponse(
				100L,
				"202106092",
				"타이레놀정500밀리그람(아세트아미노펜)",
				"한국존슨앤드존슨판매(유)",
				"일반의약품",
				"아세트아미노펜",
				"흰색의 장방형",
				"해열·진통",
				null,
				DrugDataSource.PERMIT_INFO
		);
		when(drugService.searchDrugs(eq("타이레놀정 500mg"), eq("ALL"), eq(false), anyInt(), eq(1)))
				.thenReturn(new PageResponse<>(List.of(), 0, 1, 0, 0, false));
		when(drugService.searchDrugs(eq("타이레놀정"), eq("ALL"), eq(false), anyInt(), eq(1)))
				.thenReturn(new PageResponse<>(List.of(matchedDrug), 0, 1, 1, 1, false));

		MedicationDurCheckResponse durResponse = new MedicationDurCheckResponse(
				10L,
				1,
				2,
				false,
				false,
				"안전 점검 완료",
				List.of(),
				List.of()
		);
		when(medicationService.checkDurSafety(eq(1L), eq(10L), any(MedicationDurCheckRequest.class)))
				.thenReturn(durResponse);

		PrescriptionOcrDraftResponse response = medicationOcrService.createOcrDraft(1L, 10L, validFile);

		assertThat(response.provider()).isEqualTo("MOCK");
		assertThat(response.items()).hasSize(1);
		assertThat(response.items().getFirst().matchedDrug()).isNotNull();
		assertThat(response.items().getFirst().matchedDrug().itemSeq()).isEqualTo("202106092");
		assertThat(response.durCheck().checkedCount()).isEqualTo(1);

		ArgumentCaptor<MedicationDurCheckRequest> durCaptor = ArgumentCaptor.forClass(MedicationDurCheckRequest.class);
		verify(medicationService).checkDurSafety(eq(1L), eq(10L), durCaptor.capture());
		assertThat(durCaptor.getValue().itemSeqs()).containsExactly("202106092");
		assertThat(durCaptor.getValue().resolveIncludeActiveMedications()).isTrue();
	}

	@Test
	@DisplayName("특수문자·괄호·함량이 포함된 OCR 약물명을 3단계 후보로 정규화하고 중복 없이 생성한다")
	void buildSearchCandidatesNormalizesAndDeduplicates() {
		assertThat(medicationOcrService.buildSearchCandidates("타이레놀정_500mg"))
				.containsExactly("타이레놀정 500mg", "타이레놀정");
		assertThat(medicationOcrService.buildSearchCandidates("코싹엘정-10mg(함량)"))
				.containsExactly("코싹엘정 10mg(함량)", "코싹엘정");
		assertThat(medicationOcrService.buildSearchCandidates("아목시실린/클라불란산\u00b7정 625mg"))
				.containsExactly("아목시실린 클라불란산 정 625mg", "아목시실린 클라불란산 정", "아목시실린");
	}

	@Test
	@DisplayName("특수문자 포함 OCR 약물명이 1차 검색 실패 시 2·3차 폴백으로 매칭되고 원본명 유지 및 DUR 자동 점검에 연결된다")
	void createOcrDraftMatchesSpecialCharMedicationsViaFallbackAndRunsDurCheck() {
		PrescriptionOcrClient customClient = mock(PrescriptionOcrClient.class);
		when(customClient.extract(any(), anyString(), any()))
				.thenReturn(new OcrExtractionResult(
						"GEMINI",
						List.of(
								new OcrExtractedMedication(
										"타이레놀정_500mg",
										new BigDecimal("1.00"),
										DosageUnit.TABLET,
										3,
										3,
										List.of(TimeSlot.MORNING, TimeSlot.LUNCH, TimeSlot.DINNER),
										0.95
								),
								new OcrExtractedMedication(
										"코싹엘정-10mg(함량)",
										new BigDecimal("1.00"),
										DosageUnit.TABLET,
										1,
										7,
										List.of(TimeSlot.BEDTIME),
										0.91
								)
						)
				));

		MedicationOcrService service = new MedicationOcrService(
				profileAccessValidator,
				customClient,
				drugService,
				medicationService
		);

		PageResponse<DrugSearchItemResponse> emptyPage = new PageResponse<>(List.of(), 0, 1, 0, 0, false);
		DrugSearchItemResponse tylenol = new DrugSearchItemResponse(
				100L, "202106092", "타이레놀정500밀리그람(아세트아미노펜)", "한국존슨앤드존슨판매(유)",
				"일반의약품", "아세트아미노펜", null, null, null, DrugDataSource.PERMIT_INFO
		);
		DrugSearchItemResponse cossac = new DrugSearchItemResponse(
				101L, "200805123", "코싹엘정", "유한양행",
				"전문의약품", "레보세티리진", null, null, null, DrugDataSource.PERMIT_INFO
		);

		when(drugService.searchDrugs(eq("타이레놀정 500mg"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(emptyPage);
		when(drugService.searchDrugs(eq("타이레놀정"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(new PageResponse<>(List.of(tylenol), 0, 1, 1, 1, false));
		when(drugService.searchDrugs(eq("코싹엘정 10mg(함량)"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(emptyPage);
		when(drugService.searchDrugs(eq("코싹엘정"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(new PageResponse<>(List.of(cossac), 0, 1, 1, 1, false));

		MedicationDurCheckResponse durResponse = new MedicationDurCheckResponse(
				10L, 2, 1, false, false, "안전 점검 완료", List.of(), List.of()
		);
		when(medicationService.checkDurSafety(eq(1L), eq(10L), any(MedicationDurCheckRequest.class)))
				.thenReturn(durResponse);

		MockMultipartFile file = new MockMultipartFile("file", "rx.jpg", "image/jpeg", new byte[]{1, 2, 3});
		PrescriptionOcrDraftResponse response = service.createOcrDraft(1L, 10L, file);

		assertThat(response.items()).hasSize(2);
		assertThat(response.items().get(0).rawMedicationName()).isEqualTo("타이레놀정_500mg");
		assertThat(response.items().get(0).matchedDrug().itemSeq()).isEqualTo("202106092");
		assertThat(response.items().get(1).rawMedicationName()).isEqualTo("코싹엘정-10mg(함량)");
		assertThat(response.items().get(1).matchedDrug().itemSeq()).isEqualTo("200805123");

		ArgumentCaptor<MedicationDurCheckRequest> durCaptor = ArgumentCaptor.forClass(MedicationDurCheckRequest.class);
		verify(medicationService).checkDurSafety(eq(1L), eq(10L), durCaptor.capture());
		assertThat(durCaptor.getValue().itemSeqs()).containsExactly("202106092", "200805123");
	}
}
