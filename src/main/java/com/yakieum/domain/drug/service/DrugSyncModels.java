package com.yakieum.domain.drug.service;

import com.yakieum.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.medication.entity.Medication;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link DrugSyncOrchestrator}(트랜잭션 외부 I/O)와 {@link DrugCachePersistenceService}(짧은 DB 트랜잭션) 사이에서
 * 외부 식약처 API 수집 결과와 안전성 평가 컨텍스트를 전달하는 패키지 전용 내부 모델 모음이다.
 */
final class DrugSyncModels {

	private DrugSyncModels() {
	}

	/**
	 * 외부 API 단건 호출의 세 가지 결과 상태({@code present}, {@code empty}, {@code error})를 예외 전파 없이 표현한다.
	 * 병렬 수집 중 일부 API가 실패해도 다른 출처 응답으로 부분 병합하거나, 전체 미조회 시
	 * {@code DRUG_EXTERNAL_API_ERROR}와 {@code DRUG_NOT_FOUND}를 정확히 구분하는 데 사용한다.
	 */
	record FetchOutcome<T>(T value, RuntimeException error) {

		static <T> FetchOutcome<T> present(T value) {
			return new FetchOutcome<>(value, null);
		}

		static <T> FetchOutcome<T> empty() {
			return new FetchOutcome<>(null, null);
		}

		static <T> FetchOutcome<T> error(RuntimeException error) {
			return new FetchOutcome<>(null, error);
		}

		boolean isPresent() {
			return value != null;
		}

		boolean isError() {
			return error != null;
		}

		Optional<T> optionalValue() {
			return Optional.ofNullable(value);
		}
	}

	/**
	 * Tier 2(약물 등록·DUR 사전 점검) 단건 외부 병렬 수집 결과이다.
	 * 경량 허가 목록과 DUR 8종 조회 결과 및 허가 목록 미발견 시 폴백한 상세·e약은요 결과를 담는다.
	 */
	record Tier2FetchResult(
			FetchOutcome<MfdsPermitListItem> permitListOutcome,
			FetchOutcome<MfdsPermitDetailItem> fallbackPermitDetailOutcome,
			FetchOutcome<MfdsDrugItem> fallbackEasyOutcome,
			FetchOutcome<DurSafetyBundle> durOutcome
	) {
	}

	/**
	 * Tier 3(의약품 상세 조회) 단건 외부 병렬 수집 결과이다.
	 * 허가 상세, e약은요, DUR 8종 응답과 이미지 누락 시 허가 목록에서 보완한 이미지 URL을 담는다.
	 */
	record Tier3FetchResult(
			FetchOutcome<MfdsPermitDetailItem> permitOutcome,
			FetchOutcome<MfdsDrugItem> easyOutcome,
			FetchOutcome<DurSafetyBundle> durOutcome,
			String fallbackPermitImage
	) {
	}

	/**
	 * 의약품 상세 맞춤형 안전 경고 평가에 필요한 대상 DUR 캐시, 프로필 활성 복용 약물, 동료 약물 DUR 캐시 묶음이다.
	 */
	record DetailEvaluationContext(
			DrugDurCache durCache,
			List<Medication> activeMedications,
			Map<String, DrugDurCache> peerDurCaches
	) {
	}
}
