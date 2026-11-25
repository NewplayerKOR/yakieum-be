package com.yakieum.domain.intake.entity;

import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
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
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 일자별·스케줄별 실제 복용 이력, 대리 체크 주체 및 다시 알림(Snooze) 상태를 관리하는 엔티티.
 */
@Getter
@Entity
@Table(
		name = "intake_logs",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_intake_logs_schedule_date", columnNames = {"schedule_id", "scheduled_date"})
		},
		indexes = {
				@Index(name = "idx_intake_logs_profile_date", columnList = "profile_id, scheduled_date"),
				@Index(name = "idx_intake_logs_status_scheduled_dt", columnList = "status, scheduled_date_time"),
				@Index(name = "idx_intake_logs_status_snooze_dt", columnList = "status, next_snooze_at"),
				@Index(name = "idx_intake_logs_checked_by_user_id", columnList = "checked_by_user_id")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IntakeLog extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "schedule_id", nullable = false)
	private IntakeSchedule schedule;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "profile_id", nullable = false)
	private Profile profile;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "medication_id", nullable = false)
	private Medication medication;

	@Column(name = "scheduled_date", nullable = false)
	private LocalDate scheduledDate;

	@Column(name = "scheduled_date_time", nullable = false)
	private OffsetDateTime scheduledDateTime;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 30)
	private IntakeStatus status = IntakeStatus.PENDING;

	@Column(name = "actual_taken_at")
	private OffsetDateTime actualTakenAt;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "checked_by_user_id")
	private User checkedByUser;

	@Column(name = "snooze_count", nullable = false)
	private int snoozeCount = 0;

	@Column(name = "next_snooze_at")
	private OffsetDateTime nextSnoozeAt;

	@Column(name = "note", length = 500)
	private String note;

	@Column(name = "reminder_sent", nullable = false)
	private boolean reminderSent = false;

	@Column(name = "snooze_reminder_sent", nullable = false)
	private boolean snoozeReminderSent = false;

	@Builder
	public IntakeLog(
			IntakeSchedule schedule,
			Profile profile,
			Medication medication,
			LocalDate scheduledDate,
			OffsetDateTime scheduledDateTime,
			IntakeStatus status,
			OffsetDateTime actualTakenAt,
			User checkedByUser,
			Integer snoozeCount,
			OffsetDateTime nextSnoozeAt,
			String note
	) {
		this.schedule = schedule;
		this.profile = profile;
		this.medication = medication;
		this.scheduledDate = scheduledDate;
		this.scheduledDateTime = scheduledDateTime;
		this.status = status != null ? status : IntakeStatus.PENDING;
		this.actualTakenAt = actualTakenAt;
		this.checkedByUser = checkedByUser;
		this.snoozeCount = snoozeCount != null ? snoozeCount : 0;
		this.nextSnoozeAt = nextSnoozeAt;
		this.note = note;
	}

	/**
	 * 복용 완료(TAKEN) 상태로 전환하고 실제 복용 시각 및 체크 회원을 기록한다.
	 */
	public void markTaken(User checker, OffsetDateTime takenAt, String note) {
		this.status = IntakeStatus.TAKEN;
		this.actualTakenAt = takenAt != null ? takenAt : OffsetDateTime.now();
		this.checkedByUser = checker;
		this.nextSnoozeAt = null;
		if (note != null) {
			this.note = note;
		}
	}

	/**
	 * 복용 건너뜀(SKIPPED) 상태로 전환한다.
	 */
	public void markSkipped(User checker, String note) {
		this.status = IntakeStatus.SKIPPED;
		this.actualTakenAt = null;
		this.checkedByUser = checker;
		this.nextSnoozeAt = null;
		if (note != null) {
			this.note = note;
		}
	}

	/**
	 * 체크 취소 시 복용 예정(PENDING) 상태로 되돌린다.
	 */
	public void resetToPending() {
		this.status = IntakeStatus.PENDING;
		this.actualTakenAt = null;
		this.checkedByUser = null;
		this.nextSnoozeAt = null;
		this.snoozeReminderSent = false;
	}

	/**
	 * 다시 알림(SNOOZED) 상태로 전환하고 횟수 증가 및 다음 재알림 시각을 설정한다.
	 */
	public void snooze(OffsetDateTime nextSnoozeAt) {
		this.status = IntakeStatus.SNOOZED;
		this.snoozeCount += 1;
		this.nextSnoozeAt = nextSnoozeAt;
		this.snoozeReminderSent = false;
	}

	/**
	 * 정시 복약 알림 발송 완료 여부를 기록한다.
	 */
	public void markReminderSent() {
		this.reminderSent = true;
	}

	/**
	 * 현재 회차의 Snooze 재알림 발송 완료 여부를 기록한다.
	 */
	public void markSnoozeReminderSent() {
		this.snoozeReminderSent = true;
	}

	/**
	 * 미복용(MISSED) 상태로 전환한다.
	 */
	public void markMissed() {
		this.status = IntakeStatus.MISSED;
		this.nextSnoozeAt = null;
	}

	/**
	 * 스케줄 시각 변경 시 당일 미체크 로그의 복용 예정 일시를 갱신한다.
	 */
	public void updateScheduledDateTime(OffsetDateTime scheduledDateTime) {
		if (scheduledDateTime != null) {
			this.scheduledDateTime = scheduledDateTime;
		}
	}
}
