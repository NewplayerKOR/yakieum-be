package com.yakieum.domain.medication.service;

import com.yakieum.domain.drug.dto.DrugWarningResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.service.DrugSafetyWarningEvaluator;
import com.yakieum.domain.drug.service.DrugSafetyWarningEvaluator.CrossCheckCandidate;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.domain.medication.dto.DurCheckItemResponse;
import com.yakieum.domain.medication.dto.DurConflictItemResponse;
import com.yakieum.domain.medication.dto.MedicationCreateRequest;
import com.yakieum.domain.medication.dto.MedicationDurCheckRequest;
import com.yakieum.domain.medication.dto.MedicationDurCheckResponse;
import com.yakieum.domain.medication.dto.MedicationResponse;
import com.yakieum.domain.medication.dto.MedicationUpdateRequest;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.medication.service.MedicationDepletionCalculator.DepletionEstimate;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필별 복용 약물(Medication) CRUD, 그룹 관리, 잔여 수량·소진 예측, DUR 교차 안전 경고 평가 및
 * 다건 사전 안전 점검을 담당하는 서비스이다 (SRS.md 4.5, 5.2, 5.6, 5.8절, API_SPEC.md 7.1~7.4절).
 *
 * <p>조회와 사전 점검은 {@code VIEWER} 이상, 등록·수정·비활성화는 {@code EDITOR} 이상 권한을
 * {@link ProfileAccessValidator}로 검증한다. 외부 식약처 API 동기화가 수반되는 메서드는
 * {@code Propagation.NOT_SUPPORTED}로 실행해 외부 HTTP 대기 중 DB 커넥션 풀 점유를 방지한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MedicationService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	// 다건 DUR 사전 점검 단건 요청의 최대 허용 품목 수이다(요청 DTO의 @Size 상한과 일치시킨다).
	private static final int MAX_DUR_CHECK_ITEMS = 20;
	private static final String DUR_CHECK_WARNING_NOTICE =
			"금기·주의가 감지된 의약품은 임의로 복용하거나 중단하지 말고, 처방·복용 전 반드시 담당 의사 또는 약사와 상담하세요.";

	private final MedicationRepository medicationRepository;
	private final IntakeScheduleRepository intakeScheduleRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final DrugService drugService;
	private final DrugSafetyWarningEvaluator drugSafetyWarningEvaluator;
	private final MedicationDepletionCalculator depletionCalculator;

	/**
	 * 특정 프로필에 복용 약물(공공데이터 연동 약품 또는 수기 입력 약물/영양제)을 등록한다 (POST /api/v1/profiles/{profileId}/medications).
	 *
	 * <p>외부 식약처 API 동기화 구간에서 DB 커넥션을 점유하지 않도록 상위 트랜잭션을 열지 않는다.
	 * PRN 제약({@code minIntervalHours}, {@code maxDailyDoses}) 범위 검증은 요청 DTO의 Bean Validation에서 선행한다.
	 *
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @param profileId 약물을 등록할 프로필 ID
	 * @param request 약물 등록 요청 DTO
	 * @return 저장된 약물 정보와 8대 안전 경고 평가 결과를 담은 응답 DTO
	 * @throws BusinessException 편집 권한이 없거나 지정한 품목기준코드의 의약품을 찾을 수 없으면 예외를 발생시킨다.
	 */
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public MedicationResponse createMedication(
			Long userId,
			Long profileId,
			MedicationCreateRequest request
	) {
		// 1. 프로필 편집 권한을 검증하고 식약처 품목기준코드가 전달되면 의약품 캐시를 조회·동기화한다.
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();

		DrugCache drugCache = null;
		if (request.itemSeq() != null && !request.itemSeq().isBlank()) {
			drugCache = drugService.getOrSyncLightweightDrugByItemSeq(request.itemSeq().trim());
		}

		// 2. 문자열 필드를 정규화하고 PRN 설정을 포함한 활성 약물 엔티티를 저장한다.
		Medication medication = Medication.builder()
				.profile(profile)
				.drugCache(drugCache)
				.displayName(request.displayName().trim())
				.groupName(normalizeNullableText(request.groupName()))
				.dosageAmount(request.dosageAmount())
				.dosageUnit(request.dosageUnit())
				.administrationRoute(request.administrationRoute())
				.totalQuantity(request.totalQuantity())
				.remainingQuantity(request.remainingQuantity())
				.instructionsMemo(normalizeNullableText(request.instructionsMemo()))
				.prn(request.prn())
				.minIntervalHours(request.minIntervalHours())
				.maxDailyDoses(request.maxDailyDoses())
				.active(true)
				.build();

		Medication saved = medicationRepository.save(medication);
		// 3. 프로필 내 기존 활성 약물과 교차 DUR 안전 경고를 평가한다(신규 등록 직후에는 스케줄이 없어 소진 예측을 생략한다).
		List<DrugWarningResponse> warnings = evaluateMedicationWarnings(saved, profile);
		return MedicationResponse.of(saved, warnings);
	}

	/**
	 * 특정 프로필의 복용 약물 목록을 조회한다 (GET /api/v1/profiles/{profileId}/medications?activeOnly=true&groupName=...).
	 *
	 * <p>목록 조회 시 N+1 쿼리를 차단하기 위해 {@code DrugCache}는 {@code LEFT JOIN FETCH}로,
	 * {@code DrugDurCache}와 활성 {@code IntakeSchedule}은 대상 약물 ID 목록 기준 배치 쿼리로 일괄 로딩한다.
	 *
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @param profileId 조회 대상 프로필 ID
	 * @param activeOnly {@code true}이면 활성 약물만, {@code false}이면 비활성 약물까지 포함한다.
	 * @param groupName {@code null}이면 전체, 공백 문자열이면 미분류 약물만, 문자열이면 일치하는 그룹 약물만 필터링한다.
	 * @return 안전 경고와 예상 소진일이 포함된 복용 약물 목록
	 */
	public List<MedicationResponse> getMedications(
			Long userId,
			Long profileId,
			boolean activeOnly,
			String groupName
	) {
		// 1. 조회 권한 검증 후 요청 조건에 맞는 약물과 DrugCache를 단일 쿼리로 로딩한다.
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();

		List<Medication> medications = activeOnly
				? safeList(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(profileId, true))
				: safeList(medicationRepository.findAllWithDrugCacheByProfileId(profileId));
		if (medications.isEmpty()) {
			return List.of();
		}

		// 2. groupName 필터나 activeOnly 여부와 무관하게 DUR 교차 경고는 프로필 전체 활성 약물(active = true) 기준으로 평가한다.
		List<Medication> activePeersPool = activeOnly
				? medications
				: medications.stream().filter(Medication::isActive).toList();
		if (activePeersPool.isEmpty() && !activeOnly) {
			activePeersPool = List.of();
		}

		// 3. 그룹 필터를 적용해 실제 응답으로 반환할 대상 약물 목록을 추린다.
		List<Medication> targetMedications = filterMedicationsByGroupName(medications, groupName);
		if (targetMedications.isEmpty()) {
			return List.of();
		}

		// 4. N+1 쿼리를 방지하기 위해 DUR 캐시와 활성 복약 스케줄을 대상 전체 기준으로 배치 조회한다.
		List<Medication> durLookupTargets = new ArrayList<>(targetMedications.size() + activePeersPool.size());
		durLookupTargets.addAll(targetMedications);
		durLookupTargets.addAll(activePeersPool);
		Map<String, DrugDurCache> durCacheMap = loadDurCacheMapForMedications(durLookupTargets);

		Map<Long, List<IntakeSchedule>> activeSchedulesByMedicationId = loadActiveSchedulesByMedicationId(targetMedications);
		LocalDate today = LocalDate.now(resolveZoneId(profile));

		// 5. 프로필 소유자 타임존 기준 오늘 날짜로 약물별 소진 예측과 DUR 경고를 조합한다.
		List<Medication> finalActivePeersPool = activePeersPool;
		return targetMedications.stream()
				.map(medication -> {
					DepletionEstimate estimate = estimateDepletion(
							medication,
							activeSchedulesByMedicationId.getOrDefault(medication.getId(), List.of()),
							today
					);
					return MedicationResponse.of(
							medication,
							evaluateSingleWithPeers(medication, profile, finalActivePeersPool, durCacheMap),
							estimate.estimatedDailyConsumption(),
							estimate.daysRemaining(),
							estimate.estimatedDepletionDate()
					);
				})
				.toList();
	}

	/**
	 * 특정 프로필의 약물 고유 그룹명 목록을 중복 제거·오름차순 정렬하여 조회한다 (GET /api/v1/profiles/{profileId}/medications/groups).
	 *
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @param profileId 조회 대상 프로필 ID
	 * @param activeOnly {@code true}이면 활성 약물의 그룹명만, {@code false}이면 전체 약물의 그룹명을 조회한다.
	 * @return 공백을 제거하고 중복을 없앤 오름차순 그룹명 목록
	 */
	public List<String> getMedicationGroups(Long userId, Long profileId, boolean activeOnly) {
		profileAccessValidator.validateViewerOrAbove(profileId, userId);

		List<String> rawGroups = activeOnly
				? medicationRepository.findDistinctGroupNamesByProfileIdAndActiveTrue(profileId)
				: medicationRepository.findDistinctGroupNamesByProfileId(profileId);

		return safeList(rawGroups).stream()
				.filter(MedicationService::hasText)
				.map(String::trim)
				.distinct()
				.sorted()
				.toList();
	}

	/**
	 * 특정 프로필의 복용 약물 상세 정보와 DUR 경고·소진 예측을 조회한다 (GET /api/v1/profiles/{profileId}/medications/{medicationId}).
	 *
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @param profileId 조회 대상 프로필 ID
	 * @param medicationId 조회 대상 약물 ID
	 * @return 복용 약물 상세 응답 DTO
	 * @throws BusinessException 권한이 없거나 프로필에 속한 약물이 없으면 {@link ErrorCode#MEDICATION_NOT_FOUND}를 발생시킨다.
	 */
	public MedicationResponse getMedicationDetail(Long userId, Long profileId, Long medicationId) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		Medication medication = findMedicationOrThrow(medicationId, profileId);

		List<DrugWarningResponse> warnings = evaluateMedicationWarnings(medication, profile);
		DepletionEstimate estimate = estimateDepletion(
				medication,
				safeList(intakeScheduleRepository.findByMedicationIdAndActiveTrue(medicationId)),
				LocalDate.now(resolveZoneId(profile))
		);
		return MedicationResponse.of(
				medication,
				warnings,
				estimate.estimatedDailyConsumption(),
				estimate.daysRemaining(),
				estimate.estimatedDepletionDate()
		);
	}

	/**
	 * 특정 프로필의 복용 약물 정보를 부분 수정한다 (PATCH /api/v1/profiles/{profileId}/medications/{medicationId}).
	 *
	 * <p>전달된 필드가 {@code null}이면 기존 값을 유지하며, {@code groupName}만 공백 문자열 전달 시 그룹 지정을 해제한다.
	 * 약물을 비활성화({@code active = false})하면 연결된 복약 스케줄도 함께 비활성화한다.
	 *
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @param profileId 수정 대상 프로필 ID
	 * @param medicationId 수정 대상 약물 ID
	 * @param request 약물 부분 수정 요청 DTO
	 * @return 수정 후 재평가된 DUR 경고와 소진 예측을 포함한 응답 DTO
	 * @throws BusinessException 편집 권한이 없거나 약물이 존재하지 않거나 표시 약품명이 공백이면 예외를 발생시킨다.
	 */
	@Transactional
	public MedicationResponse updateMedication(
			Long userId,
			Long profileId,
			Long medicationId,
			MedicationUpdateRequest request
	) {
		// 1. 편집 권한과 약물 소속을 확인하고, 표시 약품명이 전달된 경우 공백 문자열을 차단한다.
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = findMedicationOrThrow(medicationId, profileId);

		if (request.displayName() != null && request.displayName().isBlank()) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "표시 약품명은 공백일 수 없습니다.");
		}

		String normalizedDisplayName = request.displayName() != null
				? request.displayName().trim()
				: null;

		// 2. 전달된 필드만 선택적으로 반영한다(PRN 제약 범위는 DTO Bean Validation으로 검증된다).
		medication.updateMedication(
				normalizedDisplayName,
				request.dosageAmount(),
				request.dosageUnit(),
				request.totalQuantity(),
				request.remainingQuantity(),
				request.instructionsMemo(),
				request.active()
		);
		medication.patchGroupName(request.groupName());
		medication.updateAdministrationRoute(request.administrationRoute());
		medication.updatePrnSettings(
				request.prn(),
				request.minIntervalHours(),
				request.maxDailyDoses()
		);

		// 3. 약물이 비활성화되면 연결된 복약 스케줄도 일괄 비활성화해 후속 알림 발송을 중단한다.
		if (Boolean.FALSE.equals(request.active())) {
			deactivateLinkedSchedules(medicationId);
		}

		// 4. 변경된 약물 정보와 활성 스케줄을 기준으로 DUR 경고와 소진 예측을 재산출한다.
		List<DrugWarningResponse> warnings = evaluateMedicationWarnings(medication, profile);
		DepletionEstimate estimate = estimateDepletion(
				medication,
				safeList(intakeScheduleRepository.findByMedicationIdAndActiveTrue(medicationId)),
				LocalDate.now(resolveZoneId(profile))
		);
		return MedicationResponse.of(
				medication,
				warnings,
				estimate.estimatedDailyConsumption(),
				estimate.daysRemaining(),
				estimate.estimatedDepletionDate()
		);
	}

	/**
	 * 복용 기록(IntakeLog) 이력 보존을 위해 복용 약물과 연결된 스케줄을 비활성화(Soft Delete) 처리한다 (DELETE /api/v1/profiles/{profileId}/medications/{medicationId}).
	 *
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param medicationId 비활성화할 약물 ID
	 * @throws BusinessException 편집 권한이 없거나 약물이 존재하지 않으면 예외를 발생시킨다.
	 */
	@Transactional
	public void deactivateMedication(Long userId, Long profileId, Long medicationId) {
		profileAccessValidator.validateEditorOrAbove(profileId, userId);
		Medication medication = findMedicationOrThrow(medicationId, profileId);

		medication.deactivate();
		deactivateLinkedSchedules(medicationId);
	}

	/**
	 * 다건 처방전 약물 등록 전 일괄 DUR·병용금기·효능군중복 사전 안전 점검을 수행한다 (POST /api/v1/profiles/{profileId}/medications/dur-check).
	 *
	 * <p>외부 식약처 API 병렬 동기화 구간에서 DB 커넥션을 점유하지 않도록 상위 트랜잭션을 열지 않는다.
	 * 신규 후보군 내부의 상호 충돌과 기존 활성 약물과의 교차 충돌을 모두 평가하며, 대칭 충돌은 1건으로 중복 제거한다.
	 *
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @param profileId 사전 점검 대상 프로필 ID
	 * @param request 품목기준코드 목록(1~20건)과 기존 활성 약물 포함 여부를 담은 요청 DTO
	 * @return 품목별 경고 목록, 중복 제거된 교차 충돌 요약 및 상담 안내 문구를 담은 응답 DTO
	 * @throws BusinessException 조회 권한이 없거나 품목기준코드 목록이 비어 있거나 20건을 초과하면 예외를 발생시킨다.
	 */
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public MedicationDurCheckResponse checkDurSafety(
			Long userId,
			Long profileId,
			MedicationDurCheckRequest request
	) {
		// 1. 조회 권한을 검증하고 요청 품목기준코드 목록(1~20건)의 공백을 차단·중복 제거한다.
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		List<String> normalizedItemSeqs = validateAndNormalizeItemSeqs(request);

		// 2. 외부 식약처 API 병렬 동기화로 후보 의약품 캐시를 확보하고, 옵션에 따라 기존 활성 약물을 조회한다.
		Map<String, DrugCache> candidateDrugs = safeMap(
				drugService.getOrSyncLightweightDrugsByItemSeqs(normalizedItemSeqs)
		);

		boolean includeActive = request.resolveIncludeActiveMedications();
		List<Medication> activeMedications = includeActive
				? safeList(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(profileId, true))
				: List.of();

		// 3. 후보 약물과 기존 활성 약물의 DUR 캐시를 단일 배치 쿼리로 조회해 교차 비교 후보 풀을 구성한다.
		Set<String> allItemSeqs = new LinkedHashSet<>(candidateDrugs.keySet());
		for (Medication activeMed : activeMedications) {
			if (activeMed.getDrugCache() != null && hasText(activeMed.getDrugCache().getItemSeq())) {
				allItemSeqs.add(activeMed.getDrugCache().getItemSeq().trim());
			}
		}

		Map<String, DrugDurCache> durCacheMap = safeMap(drugService.findDurCacheMapByItemSeqs(allItemSeqs));
		List<CrossCheckCandidate> activeCandidates = toActiveCrossCheckCandidates(activeMedications, durCacheMap);
		List<CrossCheckCandidate> candidateCrossChecks = toCandidateCrossCheckItems(candidateDrugs, durCacheMap);

		// 4. 후보 약물별 8대 안전 경고를 평가하고, 병용금기·효능군중복 교차 충돌을 중복 제거해 수집한다.
		List<DurCheckItemResponse> items = new ArrayList<>(candidateDrugs.size());
		List<DurConflictItemResponse> conflicts = new ArrayList<>();
		Set<String> conflictDedupeKeys = new LinkedHashSet<>();

		for (DrugCache targetDrug : candidateDrugs.values()) {
			DrugDurCache targetDur = durCacheMap.get(targetDrug.getItemSeq());
			List<CrossCheckCandidate> peerCandidates = buildPeerCandidates(
					targetDrug.getItemSeq(),
					candidateCrossChecks,
					activeCandidates
			);

			List<DrugWarningResponse> warnings = safeList(drugSafetyWarningEvaluator.evaluateWithCandidates(
					targetDrug,
					targetDur,
					profile,
					peerCandidates
			));
			items.add(new DurCheckItemResponse(
					targetDrug.getItemSeq(),
					targetDrug.getItemName(),
					targetDrug.getEtcOtcName(),
					warnings
			));

			collectCrossConflicts(targetDrug, warnings, conflicts, conflictDedupeKeys);
		}

		// 5. DANGER/경고 포함 여부를 집계해 상담 안내 문구와 함께 최종 점검 결과를 구성한다.
		boolean hasDangerWarning = items.stream()
				.flatMap(item -> item.warnings().stream())
				.anyMatch(warning -> DrugSafetyWarningEvaluator.SEVERITY_DANGER.equalsIgnoreCase(warning.severity()));
		boolean hasWarning = items.stream()
				.anyMatch(item -> !item.warnings().isEmpty());
		String consultationNotice = hasWarning
				? DUR_CHECK_WARNING_NOTICE
				: DrugSafetyWarningEvaluator.DEFAULT_CONSULTATION_NOTICE;

		return new MedicationDurCheckResponse(
				profile.getId(),
				items.size(),
				activeMedications.size(),
				hasDangerWarning,
				hasWarning,
				consultationNotice,
				conflicts,
				items
		);
	}

	// 단건 약물 평가 시 프로필 전체 활성 약물과 DUR 캐시를 일괄 조회해 교차 경고를 산출한다.
	private List<DrugWarningResponse> evaluateMedicationWarnings(Medication target, Profile profile) {
		if (target == null || target.getDrugCache() == null) {
			return List.of();
		}
		List<Medication> activeMeds = safeList(
				medicationRepository.findAllWithDrugCacheByProfileIdAndActive(profile.getId(), true)
		);
		List<Medication> batchTargetAndPeers = new ArrayList<>(activeMeds.size() + 1);
		batchTargetAndPeers.add(target);
		batchTargetAndPeers.addAll(activeMeds);
		Map<String, DrugDurCache> durCacheMap = loadDurCacheMapForMedications(batchTargetAndPeers);

		return evaluateSingleWithPeers(target, profile, activeMeds, durCacheMap);
	}

	// 수기 등록 약물(drugCache == null)은 DUR 평가에서 제외하고, 교차 비교 풀에서 자기 자신을 배제한 뒤 평가한다.
	private List<DrugWarningResponse> evaluateSingleWithPeers(
			Medication target,
			Profile profile,
			List<Medication> activePeersPool,
			Map<String, DrugDurCache> durCacheMap
	) {
		if (target == null || target.getDrugCache() == null) {
			return List.of();
		}
		DrugCache drugCache = target.getDrugCache();
		DrugDurCache durCache = durCacheMap.get(drugCache.getItemSeq());
		List<Medication> peerMedications = activePeersPool.stream()
				.filter(peer -> peer != null && !Objects.equals(peer.getId(), target.getId()))
				.toList();
		return safeList(drugSafetyWarningEvaluator.evaluate(
				drugCache,
				durCache,
				profile,
				peerMedications,
				durCacheMap
		));
	}

	// 약물 목록의 유효한 품목기준코드만 모아 단일 배치 쿼리로 DUR 캐시 맵을 로딩한다(N+1 방지).
	private Map<String, DrugDurCache> loadDurCacheMapForMedications(List<Medication> medications) {
		if (medications == null || medications.isEmpty()) {
			return Map.of();
		}
		Set<String> itemSeqs = new LinkedHashSet<>();
		for (Medication med : medications) {
			if (med != null && med.getDrugCache() != null && hasText(med.getDrugCache().getItemSeq())) {
				itemSeqs.add(med.getDrugCache().getItemSeq().trim());
			}
		}
		if (itemSeqs.isEmpty()) {
			return Map.of();
		}
		return safeMap(drugService.findDurCacheMapByItemSeqs(itemSeqs));
	}

	// 품목기준코드 목록의 건수(1~20건)와 공백 항목을 검증하고 입력 순서를 보존한 채 중복을 제거한다.
	private List<String> validateAndNormalizeItemSeqs(MedicationDurCheckRequest request) {
		if (request == null || request.itemSeqs() == null || request.itemSeqs().isEmpty()) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"사전 점검할 품목기준코드 목록은 최소 1건 이상이어야 합니다."
			);
		}
		if (request.itemSeqs().size() > MAX_DUR_CHECK_ITEMS) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"사전 점검 의약품은 한 번에 최대 20건까지 요청할 수 있습니다."
			);
		}
		Set<String> deduplicated = new LinkedHashSet<>();
		for (String rawItemSeq : request.itemSeqs()) {
			if (!hasText(rawItemSeq)) {
				throw new BusinessException(
						ErrorCode.COMMON_INVALID_INPUT,
						"품목기준코드는 공백일 수 없습니다."
				);
			}
			deduplicated.add(rawItemSeq.trim());
		}
		return new ArrayList<>(deduplicated);
	}

	// 기존 복용 중인 활성 약물을 교차 검증 후보(existingMedication = true)로 변환한다.
	private List<CrossCheckCandidate> toActiveCrossCheckCandidates(
			List<Medication> activeMedications,
			Map<String, DrugDurCache> durCacheMap
	) {
		List<CrossCheckCandidate> candidates = new ArrayList<>();
		for (Medication med : activeMedications) {
			if (med == null || med.getDrugCache() == null || !hasText(med.getDrugCache().getItemSeq())) {
				continue;
			}
			DrugCache drug = med.getDrugCache();
			candidates.add(new CrossCheckCandidate(
					med.getId(),
					drug.getItemSeq(),
					drug.getItemName(),
					drug.getMainIngredient(),
					durCacheMap.get(drug.getItemSeq()),
					true
			));
		}
		return candidates;
	}

	// 신규 처방전 사전 점검 대상 의약품을 교차 검증 후보(existingMedication = false)로 변환한다.
	private List<CrossCheckCandidate> toCandidateCrossCheckItems(
			Map<String, DrugCache> candidateDrugs,
			Map<String, DrugDurCache> durCacheMap
	) {
		List<CrossCheckCandidate> candidates = new ArrayList<>(candidateDrugs.size());
		for (DrugCache drug : candidateDrugs.values()) {
			candidates.add(new CrossCheckCandidate(
					null,
					drug.getItemSeq(),
					drug.getItemName(),
					drug.getMainIngredient(),
					durCacheMap.get(drug.getItemSeq()),
					false
			));
		}
		return candidates;
	}

	// 대상 품목 자신을 제외한 나머지 신규 점검 후보와 기존 활성 약물 전체를 교차 비교 대상으로 합친다.
	private List<CrossCheckCandidate> buildPeerCandidates(
			String targetItemSeq,
			List<CrossCheckCandidate> candidateCrossChecks,
			List<CrossCheckCandidate> activeCandidates
	) {
		List<CrossCheckCandidate> peers = new ArrayList<>(candidateCrossChecks.size() + activeCandidates.size());
		for (CrossCheckCandidate candidate : candidateCrossChecks) {
			if (!targetItemSeq.equals(candidate.itemSeq())) {
				peers.add(candidate);
			}
		}
		peers.addAll(activeCandidates);
		return peers;
	}

	// 병용금기·효능군중복 경고만 선별해 충돌 요약 목록에 추가하며, 후보 간 대칭 쌍(A-B, B-A)은 사전순 키로 1건만 유지한다.
	private void collectCrossConflicts(
			DrugCache sourceDrug,
			List<DrugWarningResponse> warnings,
			List<DurConflictItemResponse> conflicts,
			Set<String> dedupeKeys
	) {
		for (DrugWarningResponse warning : warnings) {
			boolean isCrossType = DrugSafetyWarningEvaluator.WARNING_TYPE_CONCOMITANT.equals(warning.type())
					|| DrugSafetyWarningEvaluator.WARNING_TYPE_EFFICACY_DUPLICATION.equals(warning.type());
			if (!isCrossType || !hasText(warning.conflictingItemSeq())) {
				continue;
			}

			boolean existingMedication = warning.conflictingMedicationId() != null
					|| (warning.message() != null && warning.message().startsWith("현재 복용 중인"));

			String dedupeKey;
			if (existingMedication) {
				dedupeKey = warning.type() + "|EX|" + sourceDrug.getItemSeq() + "|"
						+ (warning.conflictingMedicationId() != null
						? warning.conflictingMedicationId()
						: warning.conflictingItemSeq());
			} else {
				// 신규 후보 간 충돌은 양방향 순회 시 중복 생성되므로 품목코드를 사전순으로 정렬해 단일 키로 정규화한다.
				String a = sourceDrug.getItemSeq();
				String b = warning.conflictingItemSeq();
				String orderedPair = a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
				dedupeKey = warning.type() + "|CAND|" + orderedPair;
			}

			if (!dedupeKeys.add(dedupeKey)) {
				continue;
			}

			conflicts.add(new DurConflictItemResponse(
					warning.type(),
					warning.severity(),
					sourceDrug.getItemSeq(),
					sourceDrug.getItemName(),
					warning.conflictingMedicationId(),
					warning.conflictingItemSeq(),
					warning.conflictingItemName(),
					existingMedication,
					formatConflictMessage(sourceDrug.getItemName(), warning)
			));
		}
	}

	// 평가기 원문 메시지의 접두어를 '[원본 약품명]과 ...' 형태로 통일해 다건 충돌 요약 가독성을 높인다.
	private String formatConflictMessage(String sourceItemName, DrugWarningResponse warning) {
		String raw = warning.message() == null ? "" : warning.message();
		if (raw.startsWith("현재 복용 중인 ")) {
			return "[" + sourceItemName + "]과 기존 복용 약물 " + raw.substring("현재 복용 중인 ".length());
		}
		if (raw.startsWith("동시 점검 약물 ")) {
			return "[" + sourceItemName + "]과 동시 점검 약물 " + raw.substring("동시 점검 약물 ".length());
		}
		return "[" + sourceItemName + "] - " + raw;
	}

	// 다건 약물의 활성 복약 스케줄을 IN 쿼리 1회로 일괄 조회해 약물 ID별 맵으로 그룹핑한다(목록 조회 N+1 차단).
	private Map<Long, List<IntakeSchedule>> loadActiveSchedulesByMedicationId(List<Medication> medications) {
		List<Long> medicationIds = medications.stream()
				.map(Medication::getId)
				.filter(Objects::nonNull)
				.distinct()
				.toList();
		if (medicationIds.isEmpty()) {
			return Map.of();
		}
		List<IntakeSchedule> activeSchedules = safeList(
				intakeScheduleRepository.findByMedicationIdInAndActiveTrue(medicationIds)
		);
		Map<Long, List<IntakeSchedule>> grouped = new HashMap<>();
		for (IntakeSchedule schedule : activeSchedules) {
			if (schedule != null && schedule.getMedication() != null && schedule.getMedication().getId() != null) {
				grouped.computeIfAbsent(schedule.getMedication().getId(), key -> new ArrayList<>())
						.add(schedule);
			}
		}
		return grouped;
	}

	// 단위 테스트 등에서 계산기가 주입되지 않은 경우에도 안전하게 빈 예측치를 반환한다.
	private DepletionEstimate estimateDepletion(
			Medication medication,
			List<IntakeSchedule> activeSchedules,
			LocalDate today
	) {
		if (depletionCalculator == null) {
			return DepletionEstimate.empty();
		}
		return depletionCalculator.estimate(medication, activeSchedules, today);
	}

	// 프로필 소유자 타임존을 우선 사용하고 미설정 또는 잘못된 타임존 ID이면 Asia/Seoul로 폴백한다.
	private ZoneId resolveZoneId(Profile profile) {
		if (profile != null
				&& profile.getOwnerUser() != null
				&& profile.getOwnerUser().getTimezone() != null
				&& !profile.getOwnerUser().getTimezone().isBlank()) {
			try {
				return ZoneId.of(profile.getOwnerUser().getTimezone().trim());
			} catch (DateTimeException ignored) {
				return DEFAULT_ZONE_ID;
			}
		}
		return DEFAULT_ZONE_ID;
	}

	private Medication findMedicationOrThrow(Long medicationId, Long profileId) {
		return medicationRepository.findWithDrugCacheByIdAndProfileId(medicationId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));
	}

	private void deactivateLinkedSchedules(Long medicationId) {
		List<IntakeSchedule> schedules = intakeScheduleRepository.findByMedicationId(medicationId);
		for (IntakeSchedule schedule : schedules) {
			schedule.deactivate();
		}
	}

	private static <T> List<T> safeList(List<T> input) {
		return input != null ? input : List.of();
	}

	private static <K, V> Map<K, V> safeMap(Map<K, V> input) {
		return input != null ? input : Map.of();
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

	private static String normalizeNullableText(String value) {
		return hasText(value) ? value.trim() : null;
	}

	// groupName이 null이면 전체, 공백이면 그룹 미지정 약물만, 문자열이면 트림 일치 약물만 필터링한다.
	private static List<Medication> filterMedicationsByGroupName(
			List<Medication> medications,
			String groupName
	) {
		if (groupName == null) {
			return medications;
		}
		if (groupName.isBlank()) {
			return medications.stream()
					.filter(med -> med.getGroupName() == null)
					.toList();
		}
		String normalizedGroup = groupName.trim();
		return medications.stream()
				.filter(med -> normalizedGroup.equals(med.getGroupName()))
				.toList();
	}
}
