package com.yakieum.domain.drug;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import com.yakieum.domain.drug.client.MfdsDurClient;
import com.yakieum.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.yakieum.domain.drug.client.MfdsEasyDrugClient;
import com.yakieum.domain.drug.client.MfdsPermitClient;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.repository.DrugCacheRepository;
import com.yakieum.domain.drug.repository.DrugDurCacheRepository;
import com.yakieum.domain.drug.service.DrugSearchCacheService;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.dto.MedicationCreateRequest;
import com.yakieum.domain.medication.dto.MedicationDurCheckRequest;
import com.yakieum.domain.medication.dto.MedicationDurCheckResponse;
import com.yakieum.domain.medication.dto.MedicationResponse;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.medication.service.MedicationService;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.common.PageResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * TASK-P09-DEV-03 의약품 외부 API 호출 구간의 DB 트랜잭션 분리 및 관리형 SWR 인프라 통합 테스트 클래스이다.
 * 1) 식약처 외부 API 호출 구간(searchDrugs, getOrSyncDrugCacheByItemSeq, getOrSyncLightweightDrugsByItemSeqs,
 *    MedicationService.checkDurSafety·createMedication)에서 HikariCP 커넥션 고갈을 막기 위해 DB 트랜잭션이 열리지 않는지 검증한다.
 * 2) 외부 호출 완료 직후 짧은 쓰기 트랜잭션으로 DrugCache와 DrugDurCache가 정상 커밋되는지 검증한다.
 * 3) Spring 공용 JsonMapper 빈 주입과 관리형 drugSwrExecutor 빈 활성화를 검증한다.
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase09DrugTransactionSwrIntegrationTest {

	@Autowired
	private DrugService drugService;

	@Autowired
	private DrugSearchCacheService drugSearchCacheService;

	@Autowired
	private MedicationService medicationService;

	@Autowired
	private JsonMapper sharedJsonMapper;

	@Autowired
	@Qualifier("drugSwrExecutor")
	private ExecutorService drugSwrExecutor;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private ProfileShareRepository profileShareRepository;

	@Autowired
	private ProfileRepository profileRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private DrugDurCacheRepository drugDurCacheRepository;

	@Autowired
	private DrugCacheRepository drugCacheRepository;

	// 식약처 클라이언트 모킹 콜백 내부에서 TransactionSynchronizationManager.isActualTransactionActive()를 검사해 외부 I/O 중 트랜잭션 비활성 상태를 단언한다.
	@MockitoBean
	private MfdsEasyDrugClient mfdsEasyDrugClient;

	@MockitoBean
	private MfdsPermitClient mfdsPermitClient;

	@MockitoBean
	private MfdsDurClient mfdsDurClient;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private StringRedisTemplate stringRedisTemplate;

	@BeforeEach
	void cleanUp() {
		notificationLogRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
		drugDurCacheRepository.deleteAllInBatch();
		drugCacheRepository.deleteAllInBatch();
	}

	/**
	 * DrugSearchCacheService가 개별 매퍼를 중복 생성하지 않고 Spring 공용 JsonMapper 빈을 주입받으며,
	 * 관리형 drugSwrExecutor 빈이 정상 활성 상태인지 검증한다.
	 */
	@Test
	@DisplayName("DrugSearchCacheService에 Spring 공용 JsonMapper 빈이 주입되고 drugSwrExecutor 빈이 활성화되어 있다")
	void sharedJsonMapperAndManagedSwrExecutorAreInjected() {
		Object injectedMapper = ReflectionTestUtils.getField(drugSearchCacheService, "jsonMapper");

		assertThat(injectedMapper).isSameAs(sharedJsonMapper);
		assertThat(drugSwrExecutor).isNotNull();
		assertThat(drugSwrExecutor.isShutdown()).isFalse();
	}

	/**
	 * Tier 1 통합 검색의 식약처 허가목록 호출 중 DB 트랜잭션이 점유되지 않으며,
	 * 응답 수신 후 짧은 쓰기 트랜잭션으로 요약 캐시가 정상 커밋되는지 검증한다.
	 */
	@Test
	@DisplayName("searchDrugs 실행 중 식약처 허가목록 HTTP 호출 시 DB 트랜잭션이 열리지 않으며, 결과는 짧은 트랜잭션으로 영속화된다")
	void searchDrugsDoesNotHoldDbTransactionDuringExternalApiCall() {
		AtomicBoolean txActiveDuringPermitCall = new AtomicBoolean(true);

		when(mfdsPermitClient.searchPermitList(eq("타이레놀"), isNull(), eq(1), eq(10))).thenAnswer(inv -> {
			txActiveDuringPermitCall.set(TransactionSynchronizationManager.isActualTransactionActive());
			return new MfdsPageResult<>(
					1,
					List.of(new MfdsPermitListItem(
							"202106092",
							"타이레놀정500밀리그람",
							"(주)한국얀센",
							"일반의약품",
							"https://nedrug.mfds.go.kr/img/202106092",
							"정상",
							"아세트아미노펜",
							"해열진통제",
							"20210101"
					))
			);
		});

		PageResponse<DrugSearchItemResponse> result = drugService.searchDrugs("타이레놀", "ALL", false, 0, 10);

		assertThat(txActiveDuringPermitCall.get()).isFalse();
		assertThat(result.content()).hasSize(1);
		assertThat(drugCacheRepository.findByItemSeq("202106092")).isPresent();
	}

	/**
	 * Tier 3 상세 동기화의 허가상세·e약은요·DUR 3종 병렬 호출 구간 모두에서 DB 트랜잭션이 열리지 않으며,
	 * 조회 완료 후 DrugCache와 DrugDurCache가 정상 커밋되는지 검증한다.
	 */
	@Test
	@DisplayName("Tier 3 getOrSyncDrugCacheByItemSeq 외부 병렬 조회 시 DB 트랜잭션이 열리지 않으며, 조회 후 캐시가 정상 커밋된다")
	void tier3DetailSyncDoesNotHoldDbTransactionDuringExternalApiCall() {
		AtomicBoolean txActivePermit = new AtomicBoolean(true);
		AtomicBoolean txActiveEasy = new AtomicBoolean(true);
		AtomicBoolean txActiveDur = new AtomicBoolean(true);

		when(mfdsPermitClient.findPermitDetailByItemSeq("200808876")).thenAnswer(inv -> {
			txActivePermit.set(TransactionSynchronizationManager.isActualTransactionActive());
			return Optional.of(new MfdsPermitDetailItem(
					"200808876",
					"노바스크정5밀리그램",
					"비아트리스코리아",
					"전문의약품",
					"흰색의 팔각형 정제",
					"암로디핀베실산염",
					"정상",
					"기밀용기, 실온보관",
					"<DOC><ARTICLE title=\"효능효과\"><PARAGRAPH>고혈압 치료</PARAGRAPH></ARTICLE></DOC>",
					"<DOC><ARTICLE title=\"용법용량\"><PARAGRAPH>1일 1회 5mg</PARAGRAPH></ARTICLE></DOC>",
					"<DOC><ARTICLE title=\"주의사항\"><PARAGRAPH>의사와 상담</PARAGRAPH></ARTICLE></DOC>",
					null,
					"36개월"
			));
		});
		when(mfdsEasyDrugClient.findByItemSeq("200808876")).thenAnswer(inv -> {
			txActiveEasy.set(TransactionSynchronizationManager.isActualTransactionActive());
			return Optional.of(new MfdsDrugItem(
					"비아트리스코리아",
					"노바스크정5밀리그램",
					"200808876",
					"<p>고혈압 치료</p>",
					"<p>1일 1회</p>",
					null, null, null, null, null, null, null,
					"https://nedrug.mfds.go.kr/img/200808876"
			));
		});
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("200808876")).thenAnswer(inv -> {
			txActiveDur.set(TransactionSynchronizationManager.isActualTransactionActive());
			return new DurSafetyBundle(
					List.of(), List.of(), List.of(), List.of(),
					List.of(), List.of(), List.of(), List.of()
			);
		});

		DrugCache synced = drugService.getOrSyncDrugCacheByItemSeq("200808876");

		assertThat(txActivePermit.get()).isFalse();
		assertThat(txActiveEasy.get()).isFalse();
		assertThat(txActiveDur.get()).isFalse();
		assertThat(synced.isLightweightSummary()).isFalse();
		assertThat(drugCacheRepository.findByItemSeq("200808876")).isPresent();
		assertThat(drugDurCacheRepository.findByItemSeq("200808876")).isPresent();
	}

	/**
	 * MedicationService.checkDurSafety·createMedication 및 Tier 2 배치 경량 동기화 경로에서도
	 * 외부 API 호출 구간에 DB 트랜잭션이 열리지 않아 커넥션 풀 고갈을 방지하는지 검증한다.
	 */
	@Test
	@DisplayName("Tier 2 배치 동기화 및 MedicationService.checkDurSafety·createMedication 경유 시에도 외부 API 호출 중 DB 트랜잭션이 열리지 않는다")
	void tier2AndMedicationServiceDoNotHoldDbTransactionDuringExternalApiCall() {
		User user = userRepository.save(User.builder()
				.email("tx-check@yakieum.com")
				.passwordHash("encoded")
				.name("테스터")
				.authProvider(AuthProvider.LOCAL)
				.build());
		Profile profile = profileRepository.save(Profile.builder()
				.ownerUser(user)
				.name("본인")
				.relationship(RelationshipType.SELF)
				.birthDate(LocalDate.of(1990, 5, 1))
				.build());

		AtomicBoolean txActiveDurCheckPermit = new AtomicBoolean(true);
		AtomicBoolean txActiveDurCheckDur = new AtomicBoolean(true);
		AtomicBoolean txActiveCreatePermit = new AtomicBoolean(true);

		when(mfdsPermitClient.searchPermitList(isNull(), eq("300000001"), anyInt(), anyInt())).thenAnswer(inv -> {
			txActiveDurCheckPermit.set(TransactionSynchronizationManager.isActualTransactionActive());
			return new MfdsPageResult<>(
					1,
					List.of(new MfdsPermitListItem(
							"300000001", "사전점검약A", "제약사A", "전문의약품", null, "정상", "성분A", null, null
					))
			);
		});
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("300000001")).thenAnswer(inv -> {
			txActiveDurCheckDur.set(TransactionSynchronizationManager.isActualTransactionActive());
			return new DurSafetyBundle(
					List.of(), List.of(), List.of(), List.of(),
					List.of(), List.of(), List.of(), List.of()
			);
		});

		MedicationDurCheckResponse checkResponse = medicationService.checkDurSafety(
				user.getId(),
				profile.getId(),
				new MedicationDurCheckRequest(List.of("300000001"), true)
		);
		assertThat(txActiveDurCheckPermit.get()).isFalse();
		assertThat(txActiveDurCheckDur.get()).isFalse();
		assertThat(checkResponse.items()).hasSize(1);
		assertThat(drugCacheRepository.findByItemSeq("300000001")).isPresent();

		when(mfdsPermitClient.searchPermitList(isNull(), eq("300000002"), anyInt(), anyInt())).thenAnswer(inv -> {
			txActiveCreatePermit.set(TransactionSynchronizationManager.isActualTransactionActive());
			return new MfdsPageResult<>(
					1,
					List.of(new MfdsPermitListItem(
							"300000002", "신규등록약B", "제약사B", "일반의약품", null, "정상", "성분B", null, null
					))
			);
		});
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("300000002")).thenReturn(new DurSafetyBundle(
				List.of(), List.of(), List.of(), List.of(),
				List.of(), List.of(), List.of(), List.of()
		));

		MedicationResponse created = medicationService.createMedication(
				user.getId(),
				profile.getId(),
				new MedicationCreateRequest(
						"300000002",
						"신규등록약B",
						null,
						BigDecimal.ONE,
						DosageUnit.TABLET,
						BigDecimal.TEN,
						BigDecimal.TEN,
						null
				)
		);
		assertThat(txActiveCreatePermit.get()).isFalse();
		assertThat(created.medicationId()).isNotNull();
		assertThat(drugCacheRepository.findByItemSeq("300000002")).isPresent();

		Map<String, DrugCache> batchSynced = drugService.getOrSyncLightweightDrugsByItemSeqs(
				List.of("300000001", "300000002")
		);
		assertThat(batchSynced).containsOnlyKeys("300000001", "300000002");
	}
}
