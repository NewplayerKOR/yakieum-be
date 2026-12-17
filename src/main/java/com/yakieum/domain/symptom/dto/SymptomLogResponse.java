package com.yakieum.domain.symptom.dto;

import com.yakieum.domain.symptom.entity.SymptomLog;
import com.yakieum.domain.symptom.entity.SymptomSeverity;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 복약 이상반응·증상 메모 단건 응답 DTO이다 (API_SPEC.md 12.6~12.8절).
 *
 * <p>연결 약물({@code medicationId}, {@code medicationName})과 연결 복약 기록({@code intakeLogId})은
 * 미연결 시 {@code null}이며, {@code recordedByUserName}은 기록 작성자가 탈퇴해 참조가 해제된 경우 {@code null}이다.
 */
public record SymptomLogResponse(
		Long symptomLogId,
		Long profileId,
		Long medicationId,
		String medicationName,
		Long intakeLogId,
		OffsetDateTime occurredAt,
		SymptomSeverity severity,
		List<String> symptoms,
		String memo,
		String recordedByUserName,
		OffsetDateTime createdAt
) {

	/**
	 * {@link SymptomLog} 엔티티를 응답 DTO로 변환한다.
	 * {@code symptoms} 목록은 불변 복사본({@code List.copyOf})으로 노출하고 {@code null}이면 빈 목록으로 보정한다.
	 */
	public static SymptomLogResponse from(SymptomLog log) {
		return new SymptomLogResponse(
				log.getId(),
				log.getProfile().getId(),
				log.getMedication() != null ? log.getMedication().getId() : null,
				log.getMedication() != null ? log.getMedication().getDisplayName() : null,
				log.getIntakeLog() != null ? log.getIntakeLog().getId() : null,
				log.getOccurredAt(),
				log.getSeverity(),
				log.getSymptoms() != null ? List.copyOf(log.getSymptoms()) : List.of(),
				log.getMemo(),
				log.getRecordedByUser() != null ? log.getRecordedByUser().getName() : null,
				log.getCreatedAt()
		);
	}
}
