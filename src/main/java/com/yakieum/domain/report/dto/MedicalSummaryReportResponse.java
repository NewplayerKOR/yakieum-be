package com.yakieum.domain.report.dto;

import com.yakieum.domain.drug.dto.DrugWarningResponse;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.profile.entity.Gender;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.symptom.entity.SymptomSeverity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 병원·약국 제출용 통합 복약 요약 리포트 응답 DTO이다 (SRS.md 5.13절 F4, API_SPEC.md 13.1절).
 *
 * <p>환자 기본 정보, 활성 복용 약물, 중복 제거된 DUR·알레르기 주의 요약, 상담 안내 문구({@code consultationNotice}),
 * 정기 복약 순응도, 최근 PRN 복용 요약, 최근 이상반응·증상 기록(최대 50건)을 단일 응답으로 제공한다.
 * {@code days}는 {@code periodStartDate}와 {@code periodEndDate}를 모두 포함하는 조회 일수(1~365일)이다.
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
	 * 복용 대상자 기본 정보 요약이다.
	 * {@code age}는 리포트 생성일 기준 만 나이이며, 생년월일이 미입력이거나 생성일 이후이면 {@code null}이다.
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
	 * 현재 활성 복용 약물 요약 항목이다.
	 * {@code mainIngredient}는 식약처 의약품 캐시가 연결되지 않은 수기 등록 약물이면 {@code null}이며,
	 * {@code daysRemaining}은 재고 미추적 또는 일일 소비량 산출 불가 시 {@code null}이다.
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
		 * 투여경로({@code administrationRoute})를 생략하는 호출부 호환용 보조 생성자이다.
		 * {@code administrationRoute}를 기본값 {@link AdministrationRoute#ORAL}로 위임 설정한다.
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
	 * 프로필 전체 활성 약물에서 중복 제거된 DUR·알레르기 경고 요약 항목이다.
	 * 심각도 우선순위({@code DANGER} → {@code WARNING} → 기타) 순으로 정렬되어 반환된다.
	 */
	public record DurWarningSummaryItem(
			String severity,
			String warningType,
			String message,
			List<String> relatedMedicationNames
	) {
	}

	/**
	 * 지정 기간 내 정기 복약 순응도 요약이다.
	 * {@code adherenceRate}는 전체 예정 건수 대비 복용 완료({@code TAKEN}) 비율(%)로 소수 첫째 자리까지 반올림한다.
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
	 * 지정 기간 내 필요시 복용(PRN) 전체 건수와 약물별 집계 요약이다.
	 */
	public record RecentPrnSummary(
			int totalPrnCount,
			List<PrnMedicationSummary> byMedication
	) {
	}

	/**
	 * 약물별 필요시 복용(PRN) 집계 항목이다.
	 * {@code safetyOverrideCount}는 최소 복용 간격 또는 1일 최대 횟수 가드를 강제 통과({@code force=true})해 기록한 건수이다.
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
	 * 지정 기간 내 최근 이상반응·증상 메모 항목이다(최신순 최대 50건 제한).
	 * {@code medicationName}은 특정 약물과 연결되지 않은 일반 증상 기록이면 {@code null}이다.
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
