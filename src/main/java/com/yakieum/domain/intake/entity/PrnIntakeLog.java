package com.yakieum.domain.intake.entity;

import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.user.entity.User;
import com.yakieum.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

/**
 * 필요시 복용(PRN) 약물의 개별 복용 기록 및 안전 가드 오버라이드 이력 엔티티 (SRS.md 5.12절).
 */
@Getter
@Entity
@Table(
		name = "prn_intake_logs",
		indexes = {
				@Index(name = "idx_prn_intake_logs_profile_taken", columnList = "profile_id, taken_at"),
				@Index(name = "idx_prn_intake_logs_med_taken", columnList = "medication_id, taken_at"),
				@Index(name = "idx_prn_intake_logs_checked_by_user_id", columnList = "checked_by_user_id")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PrnIntakeLog extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "profile_id", nullable = false)
	private Profile profile;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "medication_id", nullable = false)
	private Medication medication;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "checked_by_user_id")
	private User checkedByUser;

	@Column(name = "taken_at", nullable = false)
	private OffsetDateTime takenAt;

	@Column(name = "dosage_amount", nullable = false, precision = 10, scale = 2)
	private BigDecimal dosageAmount;

	@Column(name = "note", length = 500)
	private String note;

	@ColumnDefault("false")
	@Column(name = "safety_override", nullable = false)
	private boolean safetyOverride = false;

	@Builder
	public PrnIntakeLog(
			Profile profile,
			Medication medication,
			User checkedByUser,
			OffsetDateTime takenAt,
			BigDecimal dosageAmount,
			String note,
			Boolean safetyOverride
	) {
		this.profile = profile;
		this.medication = medication;
		this.checkedByUser = checkedByUser;
		this.takenAt = takenAt;
		this.dosageAmount = dosageAmount;
		this.note = note;
		this.safetyOverride = Boolean.TRUE.equals(safetyOverride);
	}
}
