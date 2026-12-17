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
 * 일자별·스케줄별 실제 정기 복용 이력, 대리 체크 주체 및 다시 알림(Snooze) 상태를 관리하는 엔티티이다.
 *
 * <p>{@code (schedule_id, scheduled_date)} 복합 유니크 제약({@code uk_intake_logs_schedule_date})으로
 * 동일 스케줄의 같은 날짜 복약 기록 중복 생성을 방지한다. {@code scheduledDate}는 프로필 소유자 타임존 기준
 * 예정 일자이며, {@code scheduledDateTime}은 해당 일자·시각에 타임존 오프셋을 결합한 복용 예정 시각이다.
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

	// 대리 복약 체크를 수행한 회원 참조이며, 미체크 상태이거나 해당 회원이 탈퇴하면 null로 유지한다.
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "checked_by_user_id")
	private User checkedByUser;

	// 단건 기록당 누적 Snooze 횟수(최대 3회 제한 검증 기준)와 다음 재알림 예정 시각이다.
	@Column(name = "snooze_count", nullable = false)
	private int snoozeCount = 0;

	@Column(name = "next_snooze_at")
	private OffsetDateTime nextSnoozeAt;

	@Column(name = "note", length = 500)
	private String note;

	// 정시 복약 알림 및 현재 회차 Snooze 재알림의 중복 발송을 차단하는 플래그이다.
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
	 * 복용 완료({@code TAKEN}) 상태로 전환하고 실제 복용 시각과 체크 회원을 기록한다.
	 *
	 * <p>{@code takenAt}이 {@code null}이면 현재 시각을 적용하고, 진행 중이던 Snooze 예약({@code nextSnoozeAt})을
	 * 초기화해 잔여 재알림을 차단한다. {@code note}는 {@code null}이 아닐 때만 덮어써 기존 메모를 보존한다.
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
	 * 의도적 복용 건너뜀({@code SKIPPED}) 상태로 전환한다.
	 *
	 * <p>{@code actualTakenAt}과 {@code nextSnoozeAt}을 초기화하고 체크 회원을 기록하며,
	 * {@code note}는 {@code null}이 아닐 때만 갱신한다.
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
	 * 체크 취소 시 복용 예정({@code PENDING}) 상태로 되돌린다.
	 *
	 * <p>복용 시각·체크 회원·다음 Snooze 시각을 초기화하고 {@code snoozeReminderSent}를 {@code false}로 재설정한다.
	 * 단, 누적 {@code snoozeCount}와 정시 알림 발송 여부({@code reminderSent})는 정책상 유지한다.
	 */
	public void resetToPending() {
		this.status = IntakeStatus.PENDING;
		this.actualTakenAt = null;
		this.checkedByUser = null;
		this.nextSnoozeAt = null;
		this.snoozeReminderSent = false;
	}

	/**
	 * 다시 알림({@code SNOOZED}) 상태로 전환하고 누적 횟수 증가 및 다음 재알림 시각을 설정한다.
	 * 새 회차의 재알림이 발송될 수 있도록 {@code snoozeReminderSent}를 {@code false}로 초기화한다.
	 */
	public void snooze(OffsetDateTime nextSnoozeAt) {
		this.status = IntakeStatus.SNOOZED;
		this.snoozeCount += 1;
		this.nextSnoozeAt = nextSnoozeAt;
		this.snoozeReminderSent = false;
	}

	/**
	 * 정시 복약 알림 발송 완료 플래그를 기록해 스케줄러의 중복 발송을 방지한다.
	 */
	public void markReminderSent() {
		this.reminderSent = true;
	}

	/**
	 * 현재 회차의 Snooze 재알림 발송 완료 플래그를 기록해 중복 발송을 방지한다.
	 */
	public void markSnoozeReminderSent() {
		this.snoozeReminderSent = true;
	}

	/**
	 * 유예 시간 경과에 따른 미복용({@code MISSED}) 상태로 전환하고 잔여 Snooze 예약을 해제한다.
	 */
	public void markMissed() {
		this.status = IntakeStatus.MISSED;
		this.nextSnoozeAt = null;
	}

	/**
	 * 스케줄 시각 변경 시 당일 미체크 로그의 복용 예정 일시를 동기화한다({@code null}이면 기존 값을 유지한다).
	 */
	public void updateScheduledDateTime(OffsetDateTime scheduledDateTime) {
		if (scheduledDateTime != null) {
			this.scheduledDateTime = scheduledDateTime;
		}
	}
}
