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
 * 프로필별 복용 약물(Medication) CRUD, 잔여 수량, DUR 교차 경고 및 다건 사전 점검 서비스 (SRS.md 4.5, 5.2, 5.6, 5.8절, API_SPEC.md 7.1~7.4절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MedicationService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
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
	 * 외부 식약처 API 동기화 구간에서 DB 커넥션을 점유하지 않도록 상위 트랜잭션을 열지 않는다.
	 */
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public MedicationResponse createMedication(
			Long userId,
			Long profileId,
			MedicationCreateRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();

		DrugCache drugCache = null;
		if (request.itemSeq() != null && !request.itemSeq().isBlank()) {
			drugCache = drugService.getOrSyncLightweightDrugByItemSeq(request.itemSeq().trim());
		}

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
		List<DrugWarningResponse> warnings = evaluateMedicationWarnings(saved, profile);
		return MedicationResponse.of(saved, warnings);
	}

	/**
	 * 특정 프로필의 복용 약물 목록을 조회한다 (GET /api/v1/profiles/{profileId}/medications?activeOnly=true&groupName=...).
	 */
	public List<MedicationResponse> getMedications(
			Long userId,
			Long profileId,
			boolean activeOnly,
			String groupName
	) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();

		List<Medication> medications = activeOnly
				? safeList(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(profileId, true))
				: safeList(medicationRepository.findAllWithDrugCacheByProfileId(profileId));
		if (medications.isEmpty()) {
			return List.of();
		}

		// groupName 필터 여부와 무관하게 DUR 교차 경고는 프로필 전체 활성 약물(active = true) 기준으로 평가한다.
		List<Medication> activePeersPool = activeOnly
				? medications
				: medications.stream().filter(Medication::isActive).toList();
		if (activePeersPool.isEmpty() && !activeOnly) {
			activePeersPool = List.of();
		}

		List<Medication> targetMedications = filterMedicationsByGroupName(medications, groupName);
		if (targetMedications.isEmpty()) {
			return List.of();
		}

		List<Medication> durLookupTargets = new ArrayList<>(targetMedications.size() + activePeersPool.size());
		durLookupTargets.addAll(targetMedications);
		durLookupTargets.addAll(activePeersPool);
		Map<String, DrugDurCache> durCacheMap = loadDurCacheMapForMedications(durLookupTargets);

		Map<Long, List<IntakeSchedule>> activeSchedulesByMedicationId = loadActiveSchedulesByMedicationId(targetMedications);
		LocalDate today = LocalDate.now(resolveZoneId(profile));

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
	 * 특정 프로필의 복용 약물 상세 정보를 조회한다 (GET /api/v1/profiles/{profileId}/medications/{medicationId}).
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
	 */
	@Transactional
	public MedicationResponse updateMedication(
			Long userId,
			Long profileId,
			Long medicationId,
			MedicationUpdateRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = findMedicationOrThrow(medicationId, profileId);

		if (request.displayName() != null && request.displayName().isBlank()) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "표시 약품명은 공백일 수 없습니다.");
		}

		String normalizedDisplayName = request.displayName() != null
				? request.displayName().trim()
				: null;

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

		if (Boolean.FALSE.equals(request.active())) {
			deactivateLinkedSchedules(medicationId);
		}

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
	 * 외부 식약처 API 병렬 동기화 구간에서 DB 커넥션을 점유하지 않도록 상위 트랜잭션을 열지 않는다.
	 */
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public MedicationDurCheckResponse checkDurSafety(
			Long userId,
			Long profileId,
			MedicationDurCheckRequest request
	) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		List<String> normalizedItemSeqs = validateAndNormalizeItemSeqs(request);

		Map<String, DrugCache> candidateDrugs = safeMap(
				drugService.getOrSyncLightweightDrugsByItemSeqs(normalizedItemSeqs)
		);

		boolean includeActive = request.resolveIncludeActiveMedications();
		List<Medication> activeMedications = includeActive
				? safeList(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(profileId, true))
				: List.of();

		Set<String> allItemSeqs = new LinkedHashSet<>(candidateDrugs.keySet());
		for (Medication activeMed : activeMedications) {
			if (activeMed.getDrugCache() != null && hasText(activeMed.getDrugCache().getItemSeq())) {
				allItemSeqs.add(activeMed.getDrugCache().getItemSeq().trim());
			}
		}

		Map<String, DrugDurCache> durCacheMap = safeMap(drugService.findDurCacheMapByItemSeqs(allItemSeqs));
		List<CrossCheckCandidate> activeCandidates = toActiveCrossCheckCandidates(activeMedications, durCacheMap);
		List<CrossCheckCandidate> candidateCrossChecks = toCandidateCrossCheckItems(candidateDrugs, durCacheMap);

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
