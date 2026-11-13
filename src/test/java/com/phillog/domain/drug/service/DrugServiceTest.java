package com.phillog.domain.drug.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.drug.client.MfdsDurClient;
import com.phillog.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.phillog.domain.drug.client.MfdsDurModels.MfdsDurItem;
import com.phillog.domain.drug.client.MfdsDurProperties;
import com.phillog.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.phillog.domain.drug.client.MfdsEasyDrugClient;
import com.phillog.domain.drug.client.MfdsEasyDrugProperties;
import com.phillog.domain.drug.client.MfdsPermitClient;
import com.phillog.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.phillog.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.phillog.domain.drug.client.MfdsPermitProperties;
import com.phillog.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.phillog.domain.drug.dto.DrugDetailResponse;
import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDataSource;
import com.phillog.domain.drug.entity.DrugDurCache;
import com.phillog.domain.drug.repository.DrugCacheRepository;
import com.phillog.domain.drug.repository.DrugDurCacheRepository;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileRole;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * DrugService 하이브리드 검색·Redis 캐싱·Virtual Threads 병렬 동기화 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class DrugServiceTest {

	@Mock
	private DrugCacheRepository drugCacheRepository;

	@Mock
	private DrugDurCacheRepository drugDurCacheRepository;

	@Mock
	private MedicationRepository medicationRepository;

	@Mock
	private MfdsEasyDrugClient mfdsEasyDrugClient;

	@Mock
	private MfdsPermitClient mfdsPermitClient;

	@Mock
	private MfdsDurClient mfdsDurClient;

	@Mock
	private MfdsEasyDrugProperties mfdsEasyDrugProperties;

	@Mock
	private MfdsPermitProperties mfdsPermitProperties;

	@Mock
	private MfdsDurProperties mfdsDurProperties;

	@Mock
	private StringRedisTemplate stringRedisTemplate;

	@Mock
	private ValueOperations<String, String> valueOperations;

	@Mock
	private DrugSafetyWarningEvaluator drugSafetyWarningEvaluator;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@InjectMocks
	private DrugService drugService;

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@BeforeEach
	void setUpRedisOps() {
		lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
	}

	@Test
	@DisplayName("검색어가 2자 미만이면 COMMON_INVALID_INPUT(400) 예외가 발생한다")
	void searchDrugsRejectsShortKeyword() {
		assertThatThrownBy(() -> drugService.searchDrugs("타", 0, 10))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);
	}

	@Test
	@DisplayName("허가목록(getDrugPrdtPrmsnInq08) 중심 검색 시 취소 품목을 제외하고 로컬 e약은요 요약 결합 및 Redis TTL 6h 캐싱을 수행한다")
	void searchDrugsUsesPermitListCombinesLocalEasyDrugAndCachesInRedis() {
		MfdsPermitListItem otcItem = new MfdsPermitListItem(
				"202106092",
				"타이레놀정500밀리그람(아세트아미노펜)",
				"(주)한국얀센",
				"일반의약품",
				"https://nedrug.mfds.go.kr/permit/202106092",
				"정상",
				"아세트아미노펜",
				null,
				null
		);
		MfdsPermitListItem rxItem = new MfdsPermitListItem(
				"200001234",
				"타이레놀ER서방정650",
				"(주)한국얀센",
				"전문의약품",
				"https://nedrug.mfds.go.kr/permit/200001234",
				"정상",
				"아세트아미노펜",
				null,
				null
		);
		MfdsPermitListItem canceledItem = new MfdsPermitListItem(
				"199900000",
				"타이레놀구형정",
				"테스트",
				"일반의약품",
				null,
				"취하",
				null,
				null,
				null
		);

		DrugCache localTylenol = DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람(아세트아미노펜)")
				.entpName("(주)한국얀센")
				.efcyQesitm("감기로 인한 발열 및 통증")
				.itemImageUrl("https://nedrug.mfds.go.kr/easydrug/202106092")
				.dataSource(DrugDataSource.EASY_DRUG)
				.lastSyncedAt(OffsetDateTime.now())
				.build();
		ReflectionTestUtils.setField(localTylenol, "id", 101L);

		when(valueOperations.get("drug:search:타이레놀:ALL:false:0:10")).thenReturn(null);
		when(mfdsPermitClient.searchPermitList("타이레놀", null, 1, 10))
				.thenReturn(new MfdsPageResult<>(3, List.of(otcItem, rxItem, canceledItem)));
		when(drugCacheRepository.findByItemSeqIn(List.of("202106092", "200001234")))
				.thenReturn(List.of(localTylenol));

		PageResponse<DrugSearchItemResponse> response = drugService.searchDrugs("타이레놀", "ALL", false, 0, 10);

		assertThat(response.content()).hasSize(2);
		DrugSearchItemResponse first = response.content().get(0);
		assertThat(first.itemSeq()).isEqualTo("202106092");
		assertThat(first.drugCacheId()).isEqualTo(101L);
		assertThat(first.efcyQesitm()).isEqualTo("감기로 인한 발열 및 통증");
		assertThat(first.itemImageUrl()).isEqualTo("https://nedrug.mfds.go.kr/easydrug/202106092");
		assertThat(first.dataSource()).isEqualTo(DrugDataSource.HYBRID);

		DrugSearchItemResponse second = response.content().get(1);
		assertThat(second.itemSeq()).isEqualTo("200001234");
		assertThat(second.drugCacheId()).isNull();
		assertThat(second.etcOtcName()).isEqualTo("전문의약품");
		assertThat(second.dataSource()).isEqualTo(DrugDataSource.PERMIT_INFO);

		verify(valueOperations).set(
				eq("drug:search:타이레놀:ALL:false:0:10"),
				anyString(),
				eq(Duration.ofHours(6))
		);
	}

	@Test
	@DisplayName("Redis 검색 캐시 Hit 시 외부 허가정보 API를 호출하지 않고 역직렬화된 결과를 반환한다")
	void searchDrugsReturnsRedisCacheHitWithoutExternalCall() {
		PageResponse<DrugSearchItemResponse> cachedPage = new PageResponse<>(
				List.of(new DrugSearchItemResponse(
						101L,
						"202106092",
						"타이레놀정500밀리그람",
						"(주)한국얀센",
						"일반의약품",
						"아세트아미노펜",
						null,
						"해열 및 진통",
						"https://img/202106092",
						DrugDataSource.HYBRID
				)),
				0,
				10,
				1L,
				1,
				false
		);
		String cachedJson = jsonMapper.writeValueAsString(cachedPage);

		when(valueOperations.get("drug:search:타이레놀:OTC:false:0:10")).thenReturn(cachedJson);

		PageResponse<DrugSearchItemResponse> response = drugService.searchDrugs("타이레놀", "OTC", false, 0, 10);

		assertThat(response.content()).hasSize(1);
		assertThat(response.content().getFirst().itemSeq()).isEqualTo("202106092");
		assertThat(response.content().getFirst().etcOtcName()).isEqualTo("일반의약품");
		verify(mfdsPermitClient, never()).searchPermitList(anyString(), any(), anyInt(), anyInt());
	}

	@Test
	@DisplayName("외부 허가정보 API 장애 시 만료된(Stale) 로컬 DB 캐시가 있으면 폴백 반환하고, 없으면 502 예외를 던진다")
	void searchDrugsFallsBackToStaleCacheOrThrows502OnExternalError() {
		DrugCache staleCache = DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람")
				.lastSyncedAt(OffsetDateTime.now().minusDays(30))
				.build();
		ReflectionTestUtils.setField(staleCache, "id", 101L);

		when(valueOperations.get(anyString())).thenReturn(null);
		when(mfdsPermitClient.searchPermitList("타이레놀", null, 1, 10))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(drugCacheRepository.findByItemNameContainingIgnoreCaseOrderByItemNameAsc(anyString(), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of(staleCache)));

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
	@DisplayName("전문의약품 등 e약은요 미존재 품목 동기화 시 Virtual Threads로 허가상세+이미지+DUR을 병렬 동기화해 PERMIT_INFO로 저장한다")
	void getOrSyncDrugCacheByItemSeqSyncsPermitAndDurInParallel() {
		MfdsPermitDetailItem permitDetail = new MfdsPermitDetailItem(
				"200808876",
				"노바스크정5밀리그람(암로디핀베실산염)",
				"한국화이자제약(주)",
				"전문의약품",
				"흰색의 팔각형 정제",
				"암로디핀베실산염 6.944mg",
				"정상",
				"기밀용기, 실온보관",
				"<DOC><SECTION><ARTICLE><PARAGRAPH>고혈압 치료</PARAGRAPH></ARTICLE></SECTION></DOC>",
				"<DOC><SECTION><ARTICLE><PARAGRAPH>1일 1회 5mg</PARAGRAPH></ARTICLE></SECTION></DOC>",
				"<DOC><SECTION><ARTICLE title=\"1. 경고\"><PARAGRAPH>저혈압 주의</PARAGRAPH></ARTICLE><ARTICLE title=\"5. 상호작용\"><PARAGRAPH>자몽주스 주의</PARAGRAPH></ARTICLE><ARTICLE title=\"6. 이상반응\"><PARAGRAPH>부종, 두통</PARAGRAPH></ARTICLE></SECTION></DOC>",
				"<DOC><SECTION><ARTICLE><PARAGRAPH>어지러울 수 있으니 운전 주의</PARAGRAPH></ARTICLE></SECTION></DOC>",
				"제조일로부터 36개월"
		);
		MfdsPermitListItem imageItem = new MfdsPermitListItem(
				"200808876",
				"노바스크정5밀리그람",
				"한국화이자제약(주)",
				"전문의약품",
				"https://nedrug.mfds.go.kr/permit/img/200808876",
				"정상",
				null,
				null,
				null
		);
		DurSafetyBundle durBundle = new DurSafetyBundle(
				List.of(new MfdsDurItem("200808876", "노바스크정", null, null, null, null, "심각한 저혈압 위험", null, "199900111", "충돌약", "M1", "충돌성분", null, null, null, null, null)),
				List.of(),
				List.of(new MfdsDurItem("200808876", "노바스크정", null, null, null, null, "임부 투여 금기", null, null, null, null, null, null, null, null, "1등급", null)),
				List.of(),
				List.of(),
				List.of(),
				List.of(new MfdsDurItem("200808876", "노바스크정", null, null, null, null, null, null, null, null, null, null, "DUR-HTN", "혈압강하제", null, null, null)),
				List.of()
		);

		when(drugCacheRepository.findByItemSeq("200808876")).thenReturn(Optional.empty());
		when(drugDurCacheRepository.findByItemSeq("200808876")).thenReturn(Optional.empty());
		when(mfdsPermitClient.findPermitDetailByItemSeq("200808876")).thenReturn(Optional.of(permitDetail));
		when(mfdsEasyDrugClient.findByItemSeq("200808876")).thenReturn(Optional.empty());
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("200808876")).thenReturn(durBundle);
		when(mfdsPermitClient.searchPermitList(null, "200808876", 1, 1))
				.thenReturn(new MfdsPageResult<>(1, List.of(imageItem)));
		when(drugDurCacheRepository.save(any(DrugDurCache.class))).thenAnswer(inv -> inv.getArgument(0));
		when(drugCacheRepository.save(any(DrugCache.class))).thenAnswer(inv -> {
			DrugCache saved = inv.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 202L);
			return saved;
		});

		DrugCache synced = drugService.getOrSyncDrugCacheByItemSeq("200808876");

		assertThat(synced.getId()).isEqualTo(202L);
		assertThat(synced.getDataSource()).isEqualTo(DrugDataSource.PERMIT_INFO);
		assertThat(synced.getEtcOtcName()).isEqualTo("전문의약품");
		assertThat(synced.getChart()).isEqualTo("흰색의 팔각형 정제");
		assertThat(synced.getMainIngredient()).isEqualTo("암로디핀베실산염 6.944mg");
		assertThat(synced.getEfcyQesitm()).isEqualTo("고혈압 치료");
		assertThat(synced.getAtpnWarnQesitm()).contains("저혈압 주의");
		assertThat(synced.getIntrcQesitm()).contains("자몽주스 주의");
		assertThat(synced.getSeQesitm()).contains("부종, 두통");
		assertThat(synced.getPnDocText()).contains("운전 주의");
		assertThat(synced.getItemImageUrl()).isEqualTo("https://nedrug.mfds.go.kr/permit/img/200808876");
		assertThat(synced.getPermitSyncedAt()).isNotNull();

		verify(drugDurCacheRepository).save(any(DrugDurCache.class));
	}

	@Test
	@DisplayName("DUR API 장애 시에도 허가정보 또는 e약은요만으로 부분 폴백 동기화에 성공한다")
	void getOrSyncDrugCacheSupportsPartialFallbackWhenDurFails() {
		MfdsDrugItem easyItem = new MfdsDrugItem(
				"(주)한국얀센",
				"타이레놀정500밀리그람",
				"202106092",
				"<p>해열 및 진통</p>",
				"<p>1회 1~2정</p>",
				null,
				null,
				null,
				null,
				"<p>실온 보관</p>",
				null,
				null,
				"https://nedrug.mfds.go.kr/img/202106092"
		);

		when(drugCacheRepository.findByItemSeq("202106092")).thenReturn(Optional.empty());
		when(drugDurCacheRepository.findByItemSeq("202106092")).thenReturn(Optional.empty());
		when(mfdsPermitClient.findPermitDetailByItemSeq("202106092"))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsEasyDrugClient.findByItemSeq("202106092")).thenReturn(Optional.of(easyItem));
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("202106092"))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(drugCacheRepository.save(any(DrugCache.class))).thenAnswer(inv -> {
			DrugCache saved = inv.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 101L);
			return saved;
		});

		DrugCache synced = drugService.getOrSyncDrugCacheByItemSeq("202106092");

		assertThat(synced.getDataSource()).isEqualTo(DrugDataSource.EASY_DRUG);
		assertThat(synced.getEfcyQesitm()).isEqualTo("해열 및 진통");
		verify(drugDurCacheRepository, never()).save(any(DrugDurCache.class));
	}

	@Test
	@DisplayName("의약품 상세 조회 시 profileId를 전달하면 DUR 요약, 상담 문구 및 활성 약물 교차 검증 warnings를 반환한다")
	void getDrugDetailIncludesProfileWarningsAndDurSummary() {
		DrugCache drugCache = DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람")
				.etcOtcName("일반의약품")
				.dataSource(DrugDataSource.HYBRID)
				.atpnQesitm("고령자는 의사 또는 약사와 상의할 것")
				.lastSyncedAt(OffsetDateTime.now())
				.build();
		ReflectionTestUtils.setField(drugCache, "id", 101L);

		DrugDurCache durCache = DrugDurCache.builder()
				.itemSeq("202106092")
				.elderlyCautionContent("고령자 주의")
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		Profile seniorProfile = Profile.builder()
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.birthDate(LocalDate.now().minusYears(74))
				.build();
		ReflectionTestUtils.setField(seniorProfile, "id", 12L);

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(seniorProfile, ProfileRole.OWNER));
		when(mfdsEasyDrugProperties.cacheTtlHours()).thenReturn(168L);
		when(mfdsDurProperties.cacheTtlHours()).thenReturn(168L);
		when(drugCacheRepository.findByItemSeq("202106092")).thenReturn(Optional.of(drugCache));
		when(drugDurCacheRepository.findByItemSeq("202106092")).thenReturn(Optional.of(durCache));
		when(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(12L, true)).thenReturn(List.of());
		when(drugSafetyWarningEvaluator.evaluate(eq(drugCache), eq(durCache), eq(seniorProfile), any(), anyMap()))
				.thenReturn(List.of(new DrugWarningResponse(
						"AGE_CAUTION",
						"WARNING",
						"DUR",
						"SENIOR",
						"고령자(만 65세 이상) 노인주의 DUR 의약품입니다. 복용 전 담당 의사 또는 약사와 반드시 상담하세요.",
						null,
						null,
						null
				)));

		DrugDetailResponse response = drugService.getDrugDetail(1L, "202106092", 12L);

		assertThat(response.drugCacheId()).isEqualTo(101L);
		assertThat(response.durSummary()).isNotNull();
		assertThat(response.durSummary().hasElderlyCaution()).isTrue();
		assertThat(response.consultationNotice()).contains("담당 의사 또는 약사");
		assertThat(response.warnings()).hasSize(1);
		assertThat(response.warnings().getFirst().type()).isEqualTo("AGE_CAUTION");
		assertThat(response.warnings().getFirst().target()).isEqualTo("SENIOR");
	}

	@Test
	@DisplayName("로컬 DB와 식약처 OpenAPI(허가상세/e약은요) 모두에 존재하지 않으면 DRUG_NOT_FOUND(404) 예외가 발생한다")
	void getDrugDetailThrowsNotFoundWhenMissingEverywhere() {
		when(drugCacheRepository.findByItemSeq("999999999")).thenReturn(Optional.empty());
		when(drugDurCacheRepository.findByItemSeq("999999999")).thenReturn(Optional.empty());
		when(mfdsPermitClient.findPermitDetailByItemSeq("999999999")).thenReturn(Optional.empty());
		when(mfdsEasyDrugClient.findByItemSeq("999999999")).thenReturn(Optional.empty());
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("999999999")).thenReturn(null);

		assertThatThrownBy(() -> drugService.getDrugDetail(1L, "999999999", null))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_NOT_FOUND);
	}

	@Test
	@DisplayName("로컬 캐시가 없는 상태에서 허가상세/e약은요 조회 중 외부 API 오류가 발생하면 DUR 응답 여부와 무관하게 DRUG_EXTERNAL_API_ERROR(502)를 던진다")
	void getDrugDetailThrowsExternalApiErrorWhenPrimarySourcesFail() {
		when(drugCacheRepository.findByItemSeq("199201802")).thenReturn(Optional.empty());
		when(drugDurCacheRepository.findByItemSeq("199201802")).thenReturn(Optional.empty());
		when(mfdsPermitClient.findPermitDetailByItemSeq("199201802"))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsEasyDrugClient.findByItemSeq("199201802"))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("199201802"))
				.thenReturn(new DurSafetyBundle(
						List.of(), List.of(), List.of(), List.of(),
						List.of(), List.of(), List.of(), List.of()
				));

		assertThatThrownBy(() -> drugService.getDrugDetail(1L, "199201802", null))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);

		verify(drugDurCacheRepository, never()).save(any());
	}
}
