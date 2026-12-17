package com.yakieum.domain.drug.service;

import com.yakieum.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.yakieum.domain.drug.client.MfdsDurModels.MfdsDurItem;
import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.yakieum.domain.drug.client.MfdsEasyDrugClient;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.client.MfdsXmlDocParser;
import com.yakieum.domain.drug.client.MfdsXmlDocParser.NbDocSections;
import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.entity.DurContraindicatedTarget;
import com.yakieum.domain.drug.repository.DrugCacheRepository;
import com.yakieum.domain.drug.repository.DrugDurCacheRepository;
import com.yakieum.domain.drug.service.DrugSyncModels.DetailEvaluationContext;
import com.yakieum.domain.drug.service.DrugSyncModels.Tier2FetchResult;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 의약품 캐시({@link DrugCache})와 DUR 캐시({@link DrugDurCache})의 짧은 DB 트랜잭션 조회·Upsert를 전담하는 서비스이다.
 *
 * <p>외부 식약처 HTTP 호출을 수행하는 {@link DrugSyncOrchestrator} 및 파사드 {@link DrugService}와 별도 스프링 빈
 * 경계로 분리되어 있다. 외부 데이터 수집이 모두 끝난 시점에만 짧은 쓰기 트랜잭션을 열어 병합·Upsert를 수행함으로써
 * 소형 {@code HikariCP(pool=5)} 커넥션 풀의 점유 시간을 최소화한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DrugCachePersistenceService {

	private final DrugCacheRepository drugCacheRepository;
	private final DrugDurCacheRepository drugDurCacheRepository;
	private final MedicationRepository medicationRepository;
	private final ProfileAccessValidator profileAccessValidator;

	public Optional<DrugCache> findDrugCacheByItemSeq(String itemSeq) {
		return drugCacheRepository.findByItemSeq(itemSeq);
	}

	public Optional<DrugDurCache> findDurCacheByItemSeq(String itemSeq) {
		return drugDurCacheRepository.findByItemSeq(itemSeq);
	}

	/**
	 * 다건 품목기준코드에 해당하는 의약품 캐시를 IN 배치 조회해 {@code itemSeq} 기준 맵으로 반환한다.
	 */
	public Map<String, DrugCache> findDrugCacheMapByItemSeqs(Collection<String> itemSeqs) {
		if (itemSeqs == null || itemSeqs.isEmpty()) {
			return Map.of();
		}
		List<DrugCache> cachedDrugs = drugCacheRepository.findByItemSeqIn(itemSeqs);
		Map<String, DrugCache> existingDrugMap = new LinkedHashMap<>();
		if (cachedDrugs != null) {
			for (DrugCache drug : cachedDrugs) {
				if (drug != null && hasText(drug.getItemSeq())) {
					existingDrugMap.putIfAbsent(drug.getItemSeq().trim(), drug);
				}
			}
		}
		return existingDrugMap;
	}

	/**
	 * 다건 품목기준코드에 해당하는 DUR 캐시를 정규화·중복 제거 후 IN 배치 조회해 {@code itemSeq} 기준 맵으로 반환한다.
	 */
	public Map<String, DrugDurCache> findDurCacheMapByItemSeqs(Collection<String> itemSeqs) {
		if (itemSeqs == null || itemSeqs.isEmpty()) {
			return Map.of();
		}
		List<String> normalized = itemSeqs.stream()
				.filter(DrugCachePersistenceService::hasText)
				.map(String::trim)
				.distinct()
				.toList();
		if (normalized.isEmpty()) {
			return Map.of();
		}
		List<DrugDurCache> caches = drugDurCacheRepository.findByItemSeqIn(normalized);
		if (caches == null || caches.isEmpty()) {
			return Map.of();
		}
		return caches.stream().collect(Collectors.toMap(
				DrugDurCache::getItemSeq,
				Function.identity(),
				(first, ignored) -> first,
				LinkedHashMap::new
		));
	}

	public Page<DrugCache> findFallbackSearchPage(String keyword, Pageable pageable) {
		return drugCacheRepository.findByItemNameContainingIgnoreCaseOrderByItemNameAsc(keyword, pageable);
	}

	public Profile validateProfileViewerOrAbove(Long profileId, Long userId) {
		return profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
	}

	/**
	 * 의약품 상세 주의사항 평가에 필요한 대상 DUR 캐시, 프로필 활성 복용 약물, 동료 약물 DUR 캐시를
	 * 단일 읽기 전용 트랜잭션으로 일괄 조회한다. 동료 약물 DUR은 IN 배치 조회로 묶어 N+1 쿼리를 방지한다.
	 */
	public DetailEvaluationContext loadDetailEvaluationContext(String itemSeq, Profile targetProfile) {
		DrugDurCache durCache = drugDurCacheRepository.findByItemSeq(itemSeq).orElse(null);

		List<Medication> activeMedications = List.of();
		Map<String, DrugDurCache> peerDurCaches = Map.of();
		if (targetProfile != null) {
			List<Medication> found = medicationRepository.findAllWithDrugCacheByProfileIdAndActive(
					targetProfile.getId(),
					true
			);
			if (found != null && !found.isEmpty()) {
				activeMedications = found;
				peerDurCaches = findDurCacheMapByMedications(activeMedications);
			}
		}
		return new DetailEvaluationContext(durCache, activeMedications, peerDurCaches);
	}

	/**
	 * Tier 1 검색 결과 허가 목록 항목을 로컬 {@link DrugCache}에 경량 Upsert하고 응답 DTO 목록으로 변환한다.
	 * 기존 로컬 캐시를 IN 쿼리로 선조회하고, 같은 응답 페이지 내 중복 {@code itemSeq}가 들어와도
	 * 유니크 제약 충돌 없이 이미 Upsert된 엔티티를 재사용하도록 로컬 맵을 즉시 갱신한다.
	 */
	@Transactional
	public List<DrugSearchItemResponse> upsertLightweightPermitItemsAndBuildResponses(
			List<MfdsPermitListItem> filteredItems
	) {
		if (filteredItems == null || filteredItems.isEmpty()) {
			return List.of();
		}
		List<String> itemSeqs = filteredItems.stream()
				.map(item -> item.itemSeq().trim())
				.distinct()
				.toList();

		Map<String, DrugCache> localCacheByItemSeq = new LinkedHashMap<>(findDrugCacheMapByItemSeqs(itemSeqs));
		List<DrugSearchItemResponse> content = new ArrayList<>(filteredItems.size());
		for (MfdsPermitListItem item : filteredItems) {
			String itemSeq = item.itemSeq().trim();
			DrugCache local = localCacheByItemSeq.get(itemSeq);
			DrugCache upserted = upsertLightweightPermitItemInternal(itemSeq, item, local);
			// 동일 페이지 안에 중복 itemSeq가 있어도 중복 INSERT를 피하도록 최신 엔티티를 맵에 반영한다.
			localCacheByItemSeq.put(itemSeq, upserted);
			content.add(toSearchItemResponse(item, upserted));
		}
		return content;
	}

	/**
	 * Tier 3 외부 병렬 동기화 결과를 단일 짧은 쓰기 트랜잭션으로 영속화한다.
	 * 트랜잭션 외부 I/O 구간 중 다른 요청이 먼저 적재했을 수 있으므로 쓰기 트랜잭션 안에서 기존 레코드를 재조회해 병합한다.
	 * 외부 2종(허가 상세·e약은요)이 모두 비어 있더라도 기존 로컬 캐시가 있으면 이를 보존해 반환한다.
	 */
	@Transactional
	public DrugCache persistTier3SyncResult(
			String itemSeq,
			Optional<MfdsPermitDetailItem> permitOpt,
			Optional<MfdsDrugItem> easyOpt,
			Optional<DurSafetyBundle> durOpt,
			String fallbackPermitImage
	) {
		if (durOpt.isPresent()) {
			DrugDurCache existingDur = drugDurCacheRepository.findByItemSeq(itemSeq).orElse(null);
			upsertDurCacheInternal(itemSeq, durOpt.get(), existingDur);
		}

		DrugCache existingDrug = drugCacheRepository.findByItemSeq(itemSeq).orElse(null);
		if (permitOpt.isEmpty() && easyOpt.isEmpty()) {
			if (existingDrug != null) {
				return existingDrug;
			}
			throw new BusinessException(ErrorCode.DRUG_NOT_FOUND);
		}

		return upsertHybridDrugCacheInternal(
				itemSeq,
				existingDrug,
				permitOpt.orElse(null),
				easyOpt.orElse(null),
				fallbackPermitImage
		);
	}

	/**
	 * Tier 2 다건 외부 병렬 동기화 결과를 단일 짧은 쓰기 트랜잭션으로 영속화하고 요청 순서를 유지해 반환한다.
	 *
	 * <p>외부 API 호출 구간 동안 다른 요청이 같은 품목을 먼저 적재하는 경합 상황을 안전하게 흡수하기 위해
	 * 트랜잭션 시작 시점에 기존 캐시를 재조회한다. 이미 적재된 품목은 중복 삽입 없이 재사용(누락 DUR만 보강)하고,
	 * 미적재 품목은 경량 허가 목록 → 상세/e약은요 폴백 순으로 저장한다.
	 */
	@Transactional
	public Map<String, DrugCache> persistTier2SyncResults(
			List<String> normalizedSeqs,
			Map<String, Tier2FetchResult> fetchedBySeq
	) {
		// 트랜잭션 외부 I/O 도중 선행 적재된 동시 요청 결과를 반영하기 위해 최신 캐시 상태를 재조회한다.
		Map<String, DrugCache> existingDrugMap = new LinkedHashMap<>(findDrugCacheMapByItemSeqs(normalizedSeqs));
		Map<String, DrugDurCache> existingDurMap = new LinkedHashMap<>(findDurCacheMapByItemSeqs(normalizedSeqs));

		Map<String, DrugCache> resultMap = new LinkedHashMap<>(normalizedSeqs.size());
		for (String seq : normalizedSeqs) {
			DrugCache existingDrug = existingDrugMap.get(seq);
			DrugDurCache existingDur = existingDurMap.get(seq);
			Tier2FetchResult fetched = fetchedBySeq.get(seq);

			// 1. 이미 로컬에 존재하는 약품은 그대로 반환하고, DUR 캐시만 비어 있으면 수집된 DUR을 보강한다.
			if (existingDrug != null) {
				if (existingDur == null && fetched != null && fetched.durOutcome().isPresent()) {
					upsertDurCacheInternal(seq, fetched.durOutcome().value(), null);
				}
				resultMap.put(seq, existingDrug);
				continue;
			}

			if (fetched == null) {
				throw new BusinessException(ErrorCode.DRUG_NOT_FOUND);
			}

			// 2. 경량 허가 목록 조회에 성공한 품목은 경량 요약 DrugCache와 DUR을 함께 저장한다.
			if (fetched.permitListOutcome().isPresent()) {
				if (fetched.durOutcome().isPresent()) {
					upsertDurCacheInternal(seq, fetched.durOutcome().value(), existingDur);
				}
				DrugCache savedSummary = upsertLightweightPermitItemInternal(
						seq,
						fetched.permitListOutcome().value(),
						null
				);
				resultMap.put(seq, savedSummary);
				continue;
			}

			// 3. 경량 허가 목록에 없던 품목은 허가 상세·e약은요 폴백 결과로 저장하며, 오류와 미존재를 구분해 예외를 던진다.
			Optional<MfdsPermitDetailItem> fallbackPermitOpt = fetched.fallbackPermitDetailOutcome().optionalValue();
			Optional<MfdsDrugItem> fallbackEasyOpt = fetched.fallbackEasyOutcome().optionalValue();
			if (fallbackPermitOpt.isEmpty() && fallbackEasyOpt.isEmpty()) {
				if (fetched.permitListOutcome().isError()
						|| fetched.fallbackPermitDetailOutcome().isError()
						|| fetched.fallbackEasyOutcome().isError()) {
					throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
				}
				throw new BusinessException(ErrorCode.DRUG_NOT_FOUND);
			}

			if (fetched.durOutcome().isPresent()) {
				upsertDurCacheInternal(seq, fetched.durOutcome().value(), existingDur);
			}
			DrugCache savedFallback = upsertHybridDrugCacheInternal(
					seq,
					null,
					fallbackPermitOpt.orElse(null),
					fallbackEasyOpt.orElse(null),
					null
			);
			resultMap.put(seq, savedFallback);
		}
		return resultMap;
	}

	/**
	 * 단건 DUR 안전성 번들을 짧은 쓰기 트랜잭션으로 Upsert한다.
	 */
	@Transactional
	public DrugDurCache upsertDurCache(String itemSeq, DurSafetyBundle bundle) {
		DrugDurCache existing = drugDurCacheRepository.findByItemSeq(itemSeq).orElse(null);
		return upsertDurCacheInternal(itemSeq, bundle, existing);
	}

	/**
	 * 백그라운드 SWR 갱신으로 수집된 최신 의약품·DUR 데이터를 짧은 쓰기 트랜잭션으로 영속화한다.
	 * 수집에 성공한 출처만 선택적으로 반영해 외부 일시 실패 시 기존 캐시 데이터가 유실되지 않도록 보호한다.
	 */
	@Transactional
	public void persistSwrRefreshResult(
			String itemSeq,
			boolean refreshDrugDetail,
			boolean refreshDur,
			Optional<MfdsPermitDetailItem> permitOpt,
			Optional<MfdsDrugItem> easyOpt,
			Optional<DurSafetyBundle> durOpt,
			String fallbackPermitImage
	) {
		if (refreshDur && durOpt.isPresent()) {
			DrugDurCache existingDur = drugDurCacheRepository.findByItemSeq(itemSeq).orElse(null);
			upsertDurCacheInternal(itemSeq, durOpt.get(), existingDur);
		}
		if (refreshDrugDetail && (permitOpt.isPresent() || easyOpt.isPresent())) {
			DrugCache existingDrug = drugCacheRepository.findByItemSeq(itemSeq).orElse(null);
			upsertHybridDrugCacheInternal(
					itemSeq,
					existingDrug,
					permitOpt.orElse(null),
					easyOpt.orElse(null),
					fallbackPermitImage
			);
		}
	}

	private Map<String, DrugDurCache> findDurCacheMapByMedications(List<Medication> medications) {
		if (medications == null || medications.isEmpty()) {
			return Map.of();
		}
		List<String> itemSeqs = medications.stream()
				.map(Medication::getDrugCache)
				.filter(cache -> cache != null && hasText(cache.getItemSeq()))
				.map(DrugCache::getItemSeq)
				.distinct()
				.toList();
		return findDurCacheMapByItemSeqs(itemSeqs);
	}

	private DrugCache upsertLightweightPermitItemInternal(
			String itemSeq,
			MfdsPermitListItem permitItem,
			DrugCache existing
	) {
		String itemName = firstNonBlank(
				cleanNullable(permitItem.itemName()),
				existing != null ? existing.getItemName() : null,
				itemSeq
		);
		String entpName = cleanNullable(permitItem.entpName());
		String etcOtcName = cleanNullable(permitItem.spcltyPblc());
		String mainIngredient = cleanNullable(permitItem.itemIngrName());
		String cancelName = cleanNullable(permitItem.cancelName());
		String itemImageUrl = cleanNullable(permitItem.bigPrdtImgUrl());

		if (existing != null) {
			existing.updateLightweightSummary(
					itemName,
					entpName,
					etcOtcName,
					mainIngredient,
					cancelName,
					itemImageUrl
			);
			DrugCache saved = drugCacheRepository.save(existing);
			return saved != null ? saved : existing;
		}

		DrugCache created = DrugCache.builder()
				.itemSeq(itemSeq)
				.itemName(itemName)
				.entpName(entpName)
				.etcOtcName(etcOtcName)
				.mainIngredient(mainIngredient)
				.cancelName(cancelName)
				.dataSource(DrugDataSource.PERMIT_INFO)
				.itemImageUrl(itemImageUrl)
				.lastSyncedAt(OffsetDateTime.now())
				.permitSyncedAt(null)
				.build();
		DrugCache saved = drugCacheRepository.save(created);
		return saved != null ? saved : created;
	}

	/**
	 * 제품 허가 상세(XML 파싱 본문·허가 메타데이터)와 e약은요(환자 친화 평문 본문·이미지)를 우선순위에 따라 병합해 Upsert한다.
	 * 복약 안내 텍스트와 이미지는 가독성이 높은 e약은요를 우선하되, 없는 필드는 허가 상세 → 기존 로컬 캐시 순으로 보완한다.
	 */
	private DrugCache upsertHybridDrugCacheInternal(
			String itemSeq,
			DrugCache existing,
			MfdsPermitDetailItem permitDetail,
			MfdsDrugItem easyDrug,
			String fallbackPermitImage
	) {
		NbDocSections nbSections = permitDetail != null
				? MfdsXmlDocParser.extractNbSections(permitDetail.nbDocData())
				: NbDocSections.empty();

		String permitEfcy = permitDetail != null ? MfdsXmlDocParser.extractPlainText(permitDetail.eeDocData()) : null;
		String permitUseMethod = permitDetail != null
				? MfdsXmlDocParser.extractPlainText(permitDetail.udDocData()) : null;
		String permitPnText = permitDetail != null
				? MfdsXmlDocParser.extractPlainText(permitDetail.pnDocData()) : null;
		String permitDeposit = permitDetail != null ? cleanNullable(permitDetail.storageMethod()) : null;

		String easyItemName = easyDrug != null ? cleanNullable(easyDrug.itemName()) : null;
		String permitItemName = permitDetail != null ? cleanNullable(permitDetail.itemName()) : null;
		String itemName = firstNonBlank(
				easyItemName,
				permitItemName,
				existing != null ? existing.getItemName() : null,
				itemSeq
		);

		String entpName = firstNonBlank(
				easyDrug != null ? cleanNullable(easyDrug.entpName()) : null,
				permitDetail != null ? cleanNullable(permitDetail.entpName()) : null,
				existing != null ? existing.getEntpName() : null,
				null
		);
		String etcOtcName = firstNonBlank(
				permitDetail != null ? cleanNullable(permitDetail.etcOtcCode()) : null,
				existing != null ? existing.getEtcOtcName() : null,
				null
		);
		String chart = firstNonBlank(
				permitDetail != null ? cleanNullable(permitDetail.chart()) : null,
				existing != null ? existing.getChart() : null,
				null
		);
		String mainIngredient = firstNonBlank(
				permitDetail != null ? cleanNullable(permitDetail.mainItemIngr()) : null,
				existing != null ? existing.getMainIngredient() : null,
				null
		);
		String cancelName = firstNonBlank(
				permitDetail != null ? cleanNullable(permitDetail.cancelName()) : null,
				existing != null ? existing.getCancelName() : null,
				null
		);

		String efcy = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.efcyQesitm()) : null,
				permitEfcy,
				existing != null ? existing.getEfcyQesitm() : null,
				null
		);
		String useMethod = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.useMethodQesitm()) : null,
				permitUseMethod,
				existing != null ? existing.getUseMethodQesitm() : null,
				null
		);
		String atpnWarn = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.atpnWarnQesitm()) : null,
				nbSections.warningText(),
				existing != null ? existing.getAtpnWarnQesitm() : null,
				null
		);
		String atpn = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.atpnQesitm()) : null,
				nbSections.fullCautionText(),
				existing != null ? existing.getAtpnQesitm() : null,
				null
		);
		String intrc = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.intrcQesitm()) : null,
				nbSections.interactionText(),
				existing != null ? existing.getIntrcQesitm() : null,
				null
		);
		String se = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.seQesitm()) : null,
				nbSections.sideEffectText(),
				existing != null ? existing.getSeQesitm() : null,
				null
		);
		String depositMethod = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.depositMethodQesitm()) : null,
				permitDeposit,
				existing != null ? existing.getDepositMethodQesitm() : null,
				null
		);
		String pnDocText = firstNonBlank(
				permitPnText,
				existing != null ? existing.getPnDocText() : null,
				null
		);
		String itemImageUrl = firstNonBlank(
				easyDrug != null ? cleanNullable(easyDrug.itemImage()) : null,
				fallbackPermitImage,
				existing != null ? existing.getItemImageUrl() : null,
				null
		);

		// 한쪽 출처만 갱신된 부분 응답에서도 기존에 확보한 상대 출처 payload가 있으면 HYBRID 출처 등급을 유지한다.
		DrugDataSource dataSource = resolveDataSource(
				permitDetail != null || (existing != null && existing.getPermitRawPayload() != null),
				easyDrug != null || (existing != null && existing.getRawPayload() != null)
		);

		Map<String, Object> easyRaw = easyDrug != null ? easyDrug.toRawPayloadMap() : null;
		Map<String, Object> permitRaw = permitDetail != null ? permitDetail.toRawPayloadMap() : null;
		OffsetDateTime permitSyncedAt = permitDetail != null ? OffsetDateTime.now() : null;

		if (existing != null) {
			existing.updateHybridSyncedData(
					itemName,
					entpName,
					etcOtcName,
					chart,
					mainIngredient,
					cancelName,
					dataSource,
					efcy,
					useMethod,
					atpnWarn,
					atpn,
					intrc,
					se,
					depositMethod,
					pnDocText,
					itemImageUrl,
					easyRaw,
					permitRaw,
					permitSyncedAt
			);
			DrugCache saved = drugCacheRepository.save(existing);
			return saved != null ? saved : existing;
		}

		DrugCache created = DrugCache.builder()
				.itemSeq(itemSeq)
				.itemName(itemName)
				.entpName(entpName)
				.etcOtcName(etcOtcName)
				.chart(chart)
				.mainIngredient(mainIngredient)
				.cancelName(cancelName)
				.dataSource(dataSource)
				.efcyQesitm(efcy)
				.useMethodQesitm(useMethod)
				.atpnWarnQesitm(atpnWarn)
				.atpnQesitm(atpn)
				.intrcQesitm(intrc)
				.seQesitm(se)
				.depositMethodQesitm(depositMethod)
				.pnDocText(pnDocText)
				.itemImageUrl(itemImageUrl)
				.rawPayload(easyRaw)
				.permitRawPayload(permitRaw)
				.lastSyncedAt(OffsetDateTime.now())
				.permitSyncedAt(permitSyncedAt)
				.build();
		DrugCache saved = drugCacheRepository.save(created);
		return saved != null ? saved : created;
	}

	/**
	 * 식약처 DUR 8종 응답 번들을 단일 품목 요약 문구, 효능군 코드·명칭, 병용금기 JSONB 대상 목록으로 정규화해 Upsert한다.
	 * 임부금기는 등급 정보를 앞에 결합해 가독성을 높이고, {@code rawPayload}에는 전체 원문 대신 8종별 건수 요약만 보관한다.
	 */
	private DrugDurCache upsertDurCacheInternal(
			String itemSeq,
			DurSafetyBundle bundle,
			DrugDurCache existing
	) {
		String ageTabooContent = summarizeDurContents(bundle.ageTaboos(), false);
		String elderlyCautionContent = summarizeDurContents(bundle.elderlyCautions(), false);
		String pregnancyTabooContent = summarizeDurContents(bundle.pregnancyTaboos(), true);
		String dosageCautionContent = summarizeDurContents(bundle.dosageCautions(), false);
		String durationCautionContent = summarizeDurContents(bundle.durationCautions(), false);
		String splitCautionContent = summarizeDurContents(bundle.splitCautions(), false);

		String efficacyGroupCode = extractFirstNonBlank(bundle.efficacyDuplications(), MfdsDurItem::durSeq);
		String efficacyGroupName = extractFirstNonBlank(bundle.efficacyDuplications(), MfdsDurItem::effectName);
		if (!hasText(efficacyGroupCode) && hasText(efficacyGroupName)) {
			efficacyGroupCode = efficacyGroupName;
		}

		List<DurContraindicatedTarget> contraindicatedItems = toContraindicatedTargets(
				bundle.concomitantContraindications()
		);
		Map<String, Object> rawPayload = buildDurRawPayload(bundle);

		if (existing != null) {
			existing.updateDurData(
					ageTabooContent,
					elderlyCautionContent,
					pregnancyTabooContent,
					dosageCautionContent,
					durationCautionContent,
					splitCautionContent,
					efficacyGroupCode,
					efficacyGroupName,
					contraindicatedItems,
					rawPayload
			);
			DrugDurCache saved = drugDurCacheRepository.save(existing);
			return saved != null ? saved : existing;
		}

		DrugDurCache created = DrugDurCache.builder()
				.itemSeq(itemSeq)
				.ageTabooContent(ageTabooContent)
				.elderlyCautionContent(elderlyCautionContent)
				.pregnancyTabooContent(pregnancyTabooContent)
				.dosageCautionContent(dosageCautionContent)
				.durationCautionContent(durationCautionContent)
				.splitCautionContent(splitCautionContent)
				.efficacyGroupCode(efficacyGroupCode)
				.efficacyGroupName(efficacyGroupName)
				.contraindicatedItems(contraindicatedItems)
				.rawPayload(rawPayload)
				.lastSyncedAt(OffsetDateTime.now())
				.build();
		DrugDurCache saved = drugDurCacheRepository.save(created);
		return saved != null ? saved : created;
	}

	private DrugSearchItemResponse toSearchItemResponse(MfdsPermitListItem permitItem, DrugCache localCache) {
		Long cacheId = localCache != null ? localCache.getId() : null;
		String itemSeq = permitItem.itemSeq().trim();
		String itemName = firstNonBlank(
				cleanNullable(permitItem.itemName()),
				localCache != null ? localCache.getItemName() : null,
				itemSeq
		);
		String entpName = firstNonBlank(
				cleanNullable(permitItem.entpName()),
				localCache != null ? localCache.getEntpName() : null,
				null
		);
		String etcOtcName = firstNonBlank(
				cleanNullable(permitItem.spcltyPblc()),
				localCache != null ? localCache.getEtcOtcName() : null,
				null
		);
		String mainIngredient = firstNonBlank(
				cleanNullable(permitItem.itemIngrName()),
				localCache != null ? localCache.getMainIngredient() : null,
				null
		);
		String chart = localCache != null ? localCache.getChart() : null;
		String efcyQesitm = localCache != null ? localCache.getEfcyQesitm() : null;
		String itemImageUrl = firstNonBlank(
				localCache != null ? cleanNullable(localCache.getItemImageUrl()) : null,
				cleanNullable(permitItem.bigPrdtImgUrl()),
				null
		);
		DrugDataSource dataSource = resolveSearchDataSource(localCache);

		return new DrugSearchItemResponse(
				cacheId,
				itemSeq,
				itemName,
				entpName,
				etcOtcName,
				mainIngredient,
				chart,
				efcyQesitm,
				itemImageUrl,
				dataSource
		);
	}

	/**
	 * 허가 목록 검색 결과에 기존 {@code EASY_DRUG} 캐시가 결합된 경우 두 출처가 합쳐졌음을 나타내기 위해 {@code HYBRID}로 표기한다.
	 */
	private DrugDataSource resolveSearchDataSource(DrugCache localCache) {
		if (localCache == null) {
			return DrugDataSource.PERMIT_INFO;
		}
		if (localCache.getDataSource() == DrugDataSource.EASY_DRUG) {
			return DrugDataSource.HYBRID;
		}
		return localCache.getDataSource();
	}

	private DrugDataSource resolveDataSource(boolean hasPermit, boolean hasEasy) {
		if (hasPermit && hasEasy) {
			return DrugDataSource.HYBRID;
		}
		if (hasPermit) {
			return DrugDataSource.PERMIT_INFO;
		}
		return DrugDataSource.EASY_DRUG;
	}

	private static String summarizeDurContents(List<MfdsDurItem> items, boolean includeGrade) {
		if (items == null || items.isEmpty()) {
			return null;
		}
		Set<String> lines = new LinkedHashSet<>();
		for (MfdsDurItem item : items) {
			if (item == null) {
				continue;
			}
			String content = cleanNullable(item.prohbtContent());
			String remark = cleanNullable(item.remark());
			String part = hasText(content) ? content : remark;
			if (!hasText(part)) {
				part = cleanNullable(item.typeName());
			}
			if (!hasText(part)) {
				continue;
			}
			if (includeGrade && hasText(item.grade())) {
				lines.add(item.grade().trim() + ": " + part);
			} else {
				lines.add(part);
			}
		}
		return lines.isEmpty() ? null : String.join(" / ", lines);
	}

	private static String extractFirstNonBlank(
			List<MfdsDurItem> items,
			Function<MfdsDurItem, String> extractor
	) {
		if (items == null || items.isEmpty()) {
			return null;
		}
		for (MfdsDurItem item : items) {
			if (item == null) {
				continue;
			}
			String val = cleanNullable(extractor.apply(item));
			if (hasText(val)) {
				return val;
			}
		}
		return null;
	}

	private static List<DurContraindicatedTarget> toContraindicatedTargets(List<MfdsDurItem> items) {
		if (items == null || items.isEmpty()) {
			return List.of();
		}
		List<DurContraindicatedTarget> targets = new ArrayList<>(items.size());
		for (MfdsDurItem item : items) {
			if (item == null) {
				continue;
			}
			targets.add(new DurContraindicatedTarget(
					cleanNullable(item.mixtureItemSeq()),
					cleanNullable(item.mixtureItemName()),
					cleanNullable(item.mixtureIngrCode()),
					cleanNullable(item.mixtureIngrName()),
					cleanNullable(item.prohbtContent()),
					cleanNullable(item.remark())
			));
		}
		return targets;
	}

	private static Map<String, Object> buildDurRawPayload(DurSafetyBundle bundle) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("concomitantCount", sizeOf(bundle.concomitantContraindications()));
		payload.put("ageTabooCount", sizeOf(bundle.ageTaboos()));
		payload.put("pregnancyTabooCount", sizeOf(bundle.pregnancyTaboos()));
		payload.put("dosageCautionCount", sizeOf(bundle.dosageCautions()));
		payload.put("durationCautionCount", sizeOf(bundle.durationCautions()));
		payload.put("elderlyCautionCount", sizeOf(bundle.elderlyCautions()));
		payload.put("efficacyDuplicationCount", sizeOf(bundle.efficacyDuplications()));
		payload.put("splitCautionCount", sizeOf(bundle.splitCautions()));
		return payload;
	}

	private static int sizeOf(Collection<?> list) {
		return list == null ? 0 : list.size();
	}

	private static String firstNonBlank(String... candidates) {
		for (String candidate : candidates) {
			if (hasText(candidate)) {
				return candidate.trim();
			}
		}
		return null;
	}

	private static String cleanNullable(String raw) {
		return hasText(raw) ? raw.trim() : null;
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}
}
