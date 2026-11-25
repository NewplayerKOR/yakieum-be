package com.yakieum.domain.schedule.entity;

import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.profile.entity.Profile;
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
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 약물의 복용 시점과 주기(슬롯, 절대 시각, 시간 간격)를 정의하는 하이브리드 복약 스케줄 엔티티.
 */
@Getter
@Entity
@Table(
		name = "intake_schedules",
		indexes = {
				@Index(name = "idx_schedules_profile_active_time", columnList = "profile_id, active, planned_time"),
				@Index(name = "idx_schedules_medication_id", columnList = "medication_id")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IntakeSchedule extends BaseTimeEntity {

	public static final String ALL_DAYS_MASK = "MON,TUE,WED,THU,FRI,SAT,SUN";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "medication_id", nullable = false)
	private Medication medication;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "profile_id", nullable = false)
	private Profile profile;

	@Enumerated(EnumType.STRING)
	@Column(name = "schedule_type", nullable = false, length = 30)
	private ScheduleType scheduleType = ScheduleType.TIME_SLOT;

	@Enumerated(EnumType.STRING)
	@Column(name = "time_slot", length = 30)
	private TimeSlot timeSlot;

	@Enumerated(EnumType.STRING)
	@Column(name = "meal_timing", nullable = false, length = 30)
	private MealTiming mealTiming = MealTiming.ANYTIME;

	@Column(name = "planned_time", nullable = false)
	private LocalTime plannedTime;

	@Column(name = "interval_hours")
	private Integer intervalHours;

	@Column(name = "days_of_week_mask", nullable = false, length = 50)
	private String daysOfWeekMask = ALL_DAYS_MASK;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	@Column(name = "end_date")
	private LocalDate endDate;

	@Column(name = "alarm_enabled", nullable = false)
	private boolean alarmEnabled = true;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	@Builder
	public IntakeSchedule(
			Medication medication,
			Profile profile,
			ScheduleType scheduleType,
			TimeSlot timeSlot,
			MealTiming mealTiming,
			LocalTime plannedTime,
			Integer intervalHours,
			String daysOfWeekMask,
			LocalDate startDate,
			LocalDate endDate,
			Boolean alarmEnabled,
			Boolean active
	) {
		this.medication = medication;
		this.profile = profile;
		this.scheduleType = scheduleType != null ? scheduleType : ScheduleType.TIME_SLOT;
		this.timeSlot = timeSlot;
		this.mealTiming = mealTiming != null ? mealTiming : MealTiming.ANYTIME;
		this.plannedTime = plannedTime;
		this.intervalHours = intervalHours;
		this.daysOfWeekMask = (daysOfWeekMask != null && !daysOfWeekMask.isBlank())
				? daysOfWeekMask
				: ALL_DAYS_MASK;
		this.startDate = startDate;
		this.endDate = endDate;
		this.alarmEnabled = alarmEnabled != null ? alarmEnabled : true;
		this.active = active != null ? active : true;
	}

	/**
	 * 복약 스케줄 설정을 수정한다.
	 */
	public void updateSchedule(
			ScheduleType scheduleType,
			TimeSlot timeSlot,
			MealTiming mealTiming,
			LocalTime plannedTime,
			Integer intervalHours,
			String daysOfWeekMask,
			LocalDate startDate,
			LocalDate endDate,
			Boolean alarmEnabled,
			Boolean active
	) {
		if (scheduleType != null) {
			this.scheduleType = scheduleType;
		}
		this.timeSlot = timeSlot;
		if (mealTiming != null) {
			this.mealTiming = mealTiming;
		}
		if (plannedTime != null) {
			this.plannedTime = plannedTime;
		}
		this.intervalHours = intervalHours;
		if (daysOfWeekMask != null && !daysOfWeekMask.isBlank()) {
			this.daysOfWeekMask = daysOfWeekMask;
		}
		if (startDate != null) {
			this.startDate = startDate;
		}
		this.endDate = endDate;
		if (alarmEnabled != null) {
			this.alarmEnabled = alarmEnabled;
		}
		if (active != null) {
			this.active = active;
		}
	}

	/**
	 * 스케줄을 비활성화 처리한다.
	 */
	public void deactivate() {
		this.active = false;
	}
}
