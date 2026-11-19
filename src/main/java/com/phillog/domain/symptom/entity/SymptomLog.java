package com.phillog.domain.symptom.entity;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.user.entity.User;
import com.phillog.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 복약 이상반응·증상 메모 엔티티 (SRS.md 5.12.4절).
 */
@Getter
@Entity
@Table(
		name = "symptom_logs",
		indexes = {
				@Index(name = "idx_symptom_logs_profile_occurred", columnList = "profile_id, occurred_at"),
				@Index(name = "idx_symptom_logs_profile_med_occurred", columnList = "profile_id, medication_id, occurred_at"),
				@Index(name = "idx_symptom_logs_recorded_by_user_id", columnList = "recorded_by_user_id")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SymptomLog extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "profile_id", nullable = false)
	private Profile profile;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "medication_id")
	private Medication medication;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "intake_log_id")
	private IntakeLog intakeLog;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "recorded_by_user_id")
	private User recordedByUser;

	@Column(name = "occurred_at", nullable = false)
	private OffsetDateTime occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "severity", nullable = false, length = 20)
	private SymptomSeverity severity;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "symptoms_json")
	private List<String> symptoms = new ArrayList<>();

	@Column(name = "memo", length = 1000)
	private String memo;

	@Builder
	public SymptomLog(
			Profile profile,
			Medication medication,
			IntakeLog intakeLog,
			User recordedByUser,
			OffsetDateTime occurredAt,
			SymptomSeverity severity,
			List<String> symptoms,
			String memo
	) {
		this.profile = profile;
		this.medication = medication;
		this.intakeLog = intakeLog;
		this.recordedByUser = recordedByUser;
		this.occurredAt = occurredAt;
		this.severity = severity;
		this.symptoms = symptoms != null ? new ArrayList<>(symptoms) : new ArrayList<>();
		this.memo = memo;
	}

	/**
	 * 이상반응·증상 기록의 필드를 부분 수정한다.
	 */
	public void update(
			Medication medication,
			boolean updateMedication,
			IntakeLog intakeLog,
			boolean updateIntakeLog,
			OffsetDateTime occurredAt,
			SymptomSeverity severity,
			List<String> symptoms,
			String memo
	) {
		if (updateMedication) {
			this.medication = medication;
		}
		if (updateIntakeLog) {
			this.intakeLog = intakeLog;
		}
		if (occurredAt != null) {
			this.occurredAt = occurredAt;
		}
		if (severity != null) {
			this.severity = severity;
		}
		if (symptoms != null) {
			this.symptoms = new ArrayList<>(symptoms);
		}
		if (memo != null) {
			this.memo = memo.isBlank() ? null : memo.trim();
		}
	}
}
