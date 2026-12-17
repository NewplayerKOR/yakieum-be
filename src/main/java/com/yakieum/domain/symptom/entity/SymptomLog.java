package com.yakieum.domain.symptom.entity;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.user.entity.User;
import com.yakieum.global.common.BaseTimeEntity;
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
 * 프로필별 복약 이상반응·증상 메모를 저장하는 엔티티이다 (SRS.md 5.12.4절).
 *
 * <p>선택적으로 특정 약물({@code medication}) 또는 정기 복약 기록({@code intakeLog})과 연결할 수 있으며,
 * 증상 태그 목록은 JSON 컬럼({@code symptoms_json})으로 영속화한다.
 * 기록 작성자({@code recordedByUser})는 작성자 회원 탈퇴 시 {@code null}로 비워져 기록 자체를 보존한다.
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
	 * 전달된 필드만 선택적으로 반영해 이상반응·증상 기록을 부분 수정한다.
	 *
	 * <p>{@code medication}과 {@code intakeLog}는 선택 연관 관계이므로 요청에 해당 ID가 포함된 경우에만
	 * 갱신하도록 명시적 플래그({@code updateMedication}, {@code updateIntakeLog})로 구분한다.
	 * {@code memo}는 공백 문자열만 전달되면 {@code null}로 비워 기존 메모를 제거한다.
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
