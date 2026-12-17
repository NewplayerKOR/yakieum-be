package com.yakieum.domain.medication.entity;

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

/**
 * 약물 재처방·리필 수량 가산 전후의 스냅샷과 기록 주체를 보관하는 감사 이력 엔티티이다 (SRS.md 5.12.3절).
 *
 * <p>공유 프로필에서 리필을 기록한 보호자 계정이 탈퇴하더라도 리필 감사 이력을 유지할 수 있도록
 * {@code recordedByUser} 연관 관계는 {@code nullable}로 허용한다.
 */
@Getter
@Entity
@Table(
		name = "medication_refill_logs",
		indexes = {
				@Index(name = "idx_refill_logs_medication_refilled", columnList = "medication_id, refilled_at"),
				@Index(name = "idx_refill_logs_profile_id", columnList = "profile_id"),
				@Index(name = "idx_refill_logs_recorded_by_user_id", columnList = "recorded_by_user_id")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MedicationRefillLog extends BaseTimeEntity {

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
	@JoinColumn(name = "recorded_by_user_id")
	private User recordedByUser;

	@Column(name = "added_quantity", nullable = false, precision = 10, scale = 2)
	private BigDecimal addedQuantity;

	@Column(name = "previous_remaining", precision = 10, scale = 2)
	private BigDecimal previousRemaining;

	@Column(name = "new_remaining", nullable = false, precision = 10, scale = 2)
	private BigDecimal newRemaining;

	@Column(name = "refilled_at", nullable = false)
	private OffsetDateTime refilledAt;

	@Column(name = "memo", length = 500)
	private String memo;

	@Builder
	public MedicationRefillLog(
			Profile profile,
			Medication medication,
			User recordedByUser,
			BigDecimal addedQuantity,
			BigDecimal previousRemaining,
			BigDecimal newRemaining,
			OffsetDateTime refilledAt,
			String memo
	) {
		this.profile = profile;
		this.medication = medication;
		this.recordedByUser = recordedByUser;
		this.addedQuantity = addedQuantity;
		this.previousRemaining = previousRemaining;
		this.newRemaining = newRemaining;
		this.refilledAt = refilledAt;
		this.memo = memo;
	}
}
