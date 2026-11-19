package com.phillog.domain.symptom.dto;

import com.phillog.domain.symptom.entity.SymptomLog;
import com.phillog.domain.symptom.entity.SymptomSeverity;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 복약 이상반응·증상 메모 단건 응답 DTO (API_SPEC.md 12.6~12.8절).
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
