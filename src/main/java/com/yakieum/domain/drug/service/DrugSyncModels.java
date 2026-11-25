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
 * 의약품 동기화 오케스트레이터와 영속화 서비스 간 데이터 전달용 내부 모델 모음.
 */
final class DrugSyncModels {

	private DrugSyncModels() {
	}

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

	record Tier2FetchResult(
			FetchOutcome<MfdsPermitListItem> permitListOutcome,
			FetchOutcome<MfdsPermitDetailItem> fallbackPermitDetailOutcome,
			FetchOutcome<MfdsDrugItem> fallbackEasyOutcome,
			FetchOutcome<DurSafetyBundle> durOutcome
	) {
	}

	record Tier3FetchResult(
			FetchOutcome<MfdsPermitDetailItem> permitOutcome,
			FetchOutcome<MfdsDrugItem> easyOutcome,
			FetchOutcome<DurSafetyBundle> durOutcome,
			String fallbackPermitImage
	) {
	}

	record DetailEvaluationContext(
			DrugDurCache durCache,
			List<Medication> activeMedications,
			Map<String, DrugDurCache> peerDurCaches
	) {
	}
}
