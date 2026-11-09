package com.phillog.domain.drug.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.phillog.domain.drug.client.MfdsEasyDrugClient;
import com.phillog.domain.drug.client.MfdsEasyDrugClient.MfdsSearchResult;
import com.phillog.domain.drug.client.MfdsEasyDrugProperties;
import com.phillog.domain.drug.dto.DrugDetailResponse;
import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.repository.DrugCacheRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileRole;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * DrugService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class DrugServiceTest {

	@Mock
	private DrugCacheRepository drugCacheRepository;

	@Mock
	private MfdsEasyDrugClient mfdsEasyDrugClient;

	@Mock
	private MfdsEasyDrugProperties mfdsEasyDrugProperties;

	@Mock
	private DrugSafetyWarningEvaluator drugSafetyWarningEvaluator;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@InjectMocks
	private DrugService drugService;

	@Test
	@DisplayName("검색어가 2자 미만이면 COMMON_INVALID_INPUT(400) 예외가 발생한다")
	void searchDrugsRejectsShortKeyword() {
		assertThatThrownBy(() -> drugService.searchDrugs("타", 0, 10))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);
	}

	@Test
	@DisplayName("로컬 DB(drug_caches)에 유효기간 내 캐시가 존재하면 외부 식약처 API를 호출하지 않고 즉시 반환한다")
	void searchDrugsReturnsFreshLocalCacheWithoutExternalCall() {
		DrugCache freshCache = DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람")
				.entpName("(주)한국얀센")
				.efcyQesitm("해열 및 진통")
				.lastSyncedAt(OffsetDateTime.now().minusHours(2))
				.build();
		ReflectionTestUtils.setField(freshCache, "id", 101L);

		when(mfdsEasyDrugProperties.cacheTtlHours()).thenReturn(168L);
		when(drugCacheRepository.findByItemNameContainingIgnoreCaseOrderByItemNameAsc(anyString(), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of(freshCache)));

		PageResponse<DrugSearchItemResponse> response = drugService.searchDrugs("타이레놀", 0, 10);

		assertThat(response.content()).hasSize(1);
		assertThat(response.content().getFirst().drugCacheId()).isEqualTo(101L);
		assertThat(response.content().getFirst().itemSeq()).isEqualTo("202106092");
		verify(mfdsEasyDrugClient, never()).searchByItemName(anyString(), anyInt(), anyInt());
	}

	@Test
	@DisplayName("로컬 캐시가 비어 있으면 식약처 OpenAPI를 호출하여 DrugCache에 Upsert 저장한 뒤 반환한다")
	void searchDrugsFetchesExternalApiAndUpsertsWhenCacheMiss() {
		when(drugCacheRepository.findByItemNameContainingIgnoreCaseOrderByItemNameAsc(anyString(), any(Pageable.class)))
				.thenReturn(Page.empty());

		MfdsDrugItem externalItem = new MfdsDrugItem(
				"(주)한국얀센",
				"타이레놀정500밀리그람(아세트아미노펜)",
				"202106092",
				"<p>감기로 인한 발열 및 통증</p>",
				"<p>1회 1~2정</p>",
				"<p>음주자 주의</p>",
				"<p>고령자 주의</p>",
				"<p>알코올 병용 금지</p>",
				"<p>발진</p>",
				"<p>실온 보관</p>",
				"20210101",
				"20240501",
				"https://nedrug.mfds.go.kr/image/202106092"
		);

		when(mfdsEasyDrugClient.searchByItemName("타이레놀", 1, 10))
				.thenReturn(new MfdsSearchResult(1, List.of(externalItem)));
		when(drugCacheRepository.findByItemSeq("202106092")).thenReturn(Optional.empty());
		when(drugCacheRepository.save(any(DrugCache.class))).thenAnswer(invocation -> {
			DrugCache saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 101L);
			return saved;
		});

		PageResponse<DrugSearchItemResponse> response = drugService.searchDrugs("타이레놀", 0, 10);

		assertThat(response.content()).hasSize(1);
		assertThat(response.content().getFirst().drugCacheId()).isEqualTo(101L);
		assertThat(response.content().getFirst().efcyQesitm()).isEqualTo("감기로 인한 발열 및 통증");
		verify(drugCacheRepository).save(any(DrugCache.class));
	}

	@Test
	@DisplayName("외부 식약처 API 장애 발생 시 만료된(Stale) 로컬 캐시가 있으면 폴백 반환하고, 없으면 502 예외를 던진다")
	void searchDrugsFallsBackToStaleCacheOrThrows502OnExternalError() {
		DrugCache staleCache = DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람")
				.lastSyncedAt(OffsetDateTime.now().minusDays(30))
				.build();
		ReflectionTestUtils.setField(staleCache, "id", 101L);

		when(mfdsEasyDrugProperties.cacheTtlHours()).thenReturn(168L);
		when(drugCacheRepository.findByItemNameContainingIgnoreCaseOrderByItemNameAsc(anyString(), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of(staleCache)));
		when(mfdsEasyDrugClient.searchByItemName("타이레놀", 1, 10))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));

		PageResponse<DrugSearchItemResponse> fallbackResponse = drugService.searchDrugs("타이레놀", 0, 10);
		assertThat(fallbackResponse.content()).hasSize(1);
		assertThat(fallbackResponse.content().getFirst().itemSeq()).isEqualTo("202106092");

		when(drugCacheRepository.findByItemNameContainingIgnoreCaseOrderByItemNameAsc(anyString(), any(Pageable.class)))
				.thenReturn(Page.empty());

		assertThatThrownBy(() -> drugService.searchDrugs("타이레놀", 0, 10))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);
	}

	@Test
	@DisplayName("의약품 상세 조회 시 profileId를 전달하면 프로필 권한 검증 후 맞춤형 주의사항(warnings)을 포함해 반환한다")
	void getDrugDetailIncludesProfileWarnings() {
		DrugCache drugCache = DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람")
				.atpnQesitm("고령자는 의사 또는 약사와 상의할 것")
				.lastSyncedAt(OffsetDateTime.now())
				.build();
		ReflectionTestUtils.setField(drugCache, "id", 101L);

		Profile seniorProfile = Profile.builder()
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.birthDate(LocalDate.now().minusYears(74))
				.build();
		ReflectionTestUtils.setField(seniorProfile, "id", 12L);

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(seniorProfile, ProfileRole.OWNER));
		when(mfdsEasyDrugProperties.cacheTtlHours()).thenReturn(168L);
		when(drugCacheRepository.findByItemSeq("202106092")).thenReturn(Optional.of(drugCache));
		when(drugSafetyWarningEvaluator.evaluate(drugCache, seniorProfile))
				.thenReturn(List.of(new DrugWarningResponse(
						"AGE_CAUTION",
						"SENIOR",
						"고령자(만 65세 이상) 복용 시 주의사항이 포함된 의약품입니다."
				)));

		DrugDetailResponse response = drugService.getDrugDetail(1L, "202106092", 12L);

		assertThat(response.drugCacheId()).isEqualTo(101L);
		assertThat(response.warnings()).hasSize(1);
		assertThat(response.warnings().getFirst().type()).isEqualTo("AGE_CAUTION");
		assertThat(response.warnings().getFirst().target()).isEqualTo("SENIOR");
	}

	@Test
	@DisplayName("로컬 DB와 식약처 OpenAPI 양쪽 모두에 존재하지 않는 품목기준코드 조회 시 DRUG_NOT_FOUND(404) 예외가 발생한다")
	void getDrugDetailThrowsNotFoundWhenMissingEverywhere() {
		when(drugCacheRepository.findByItemSeq("999999999")).thenReturn(Optional.empty());
		when(mfdsEasyDrugClient.findByItemSeq("999999999")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> drugService.getDrugDetail(1L, "999999999", null))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_NOT_FOUND);
	}
}
