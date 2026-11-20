package com.phillog.domain.report.dto;

import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.medication.entity.AdministrationRoute;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.profile.entity.Gender;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.symptom.entity.SymptomSeverity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 병원·약국 제출용 통합 복약 요약 리포트 응답 DTO (SRS.md 5.13절 F4, API_SPEC.md 13.1절).
 */
public record MedicalSummaryReportResponse(
		OffsetDateTime generatedAt,
		LocalDate periodStartDate,
		LocalDate periodEndDate,
		int days,
		PatientInfo patientInfo,
		List<ActiveMedicationItem> activeMedications,
		List<DurWarningSummaryItem> durWarnings,
		String consultationNotice,
		AdherenceSummary adherenceSummary,
		RecentPrnSummary recentPrnSummary,
		List<RecentSymptomItem> recentSymptoms
) {

	/**
	 * 복용 대상자 기본 정보 요약.
	 */
	public record PatientInfo(
			Long profileId,
			String name,
			RelationshipType relationship,
			LocalDate birthDate,
			Integer age,
			Gender gender,
			boolean pregnantOrNursing,
			String allergyMemo
	) {
	}

	/**
	 * 현재 활성 복용 약물 요약 항목.
	 */
	public record ActiveMedicationItem(
			Long medicationId,
			String displayName,
			String groupName,
			String mainIngredient,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			AdministrationRoute administrationRoute,
			boolean prn,
			BigDecimal remainingQuantity,
			Integer daysRemaining,
			List<String> scheduleSummaries,
			List<DrugWarningResponse> warnings
	) {

		/**
		 * Phase 11~12 하위 호환용 생성자(투여경로 기본값 ORAL 적용).
		 */
		public ActiveMedicationItem(
				Long medicationId,
				String displayName,
				String groupName,
				String mainIngredient,
				BigDecimal dosageAmount,
				DosageUnit dosageUnit,
				boolean prn,
				BigDecimal remainingQuantity,
				Integer daysRemaining,
				List<String> scheduleSummaries,
				List<DrugWarningResponse> warnings
		) {
			this(
					medicationId,
					displayName,
					groupName,
					mainIngredient,
					dosageAmount,
					dosageUnit,
					AdministrationRoute.ORAL,
					prn,
					remainingQuantity,
					daysRemaining,
					scheduleSummaries,
					warnings
			);
		}
	}

	/**
	 * 프로필 전체 활성 약물에서 중복 제거된 DUR/알레르기 경고 요약 항목.
	 */
	public record DurWarningSummaryItem(
			String severity,
			String warningType,
			String message,
			List<String> relatedMedicationNames
	) {
	}

	/**
	 * 지정 기간 내 정기 복약 순응도 요약.
	 */
	public record AdherenceSummary(
			int totalCount,
			int takenCount,
			int missedCount,
			int skippedCount,
			double adherenceRate
	) {
	}

	/**
	 * 지정 기간 내 필요시 복용(PRN) 전체 및 약물별 요약.
	 */
	public record RecentPrnSummary(
			int totalPrnCount,
			List<PrnMedicationSummary> byMedication
	) {
	}

	/**
	 * 약물별 필요시 복용(PRN) 집계 항목.
	 */
	public record PrnMedicationSummary(
			Long medicationId,
			String displayName,
			int doseCount,
			int safetyOverrideCount,
			OffsetDateTime lastTakenAt
	) {
	}

	/**
	 * 지정 기간 내 최근 이상반응·증상 메모 항목.
	 */
	public record RecentSymptomItem(
			Long symptomLogId,
			OffsetDateTime occurredAt,
			SymptomSeverity severity,
			List<String> symptoms,
			String medicationName,
			String memo
	) {
	}
}
