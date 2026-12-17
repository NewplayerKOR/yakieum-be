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
 * 약물의 복용 시점과 주기(생활 슬롯, 절대 시각, 시간 간격)를 정의하는 하이브리드 복약 스케줄 엔티티이다.
 *
 * <p>약물({@code medication})과 프로필({@code profile}) 연관 관계는 모두 {@code FetchType.LAZY}로 유지한다.
 * 스케줄 삭제 시 물리 삭제 대신 {@link #deactivate()}로 비활성화하여 과거 복약 이력({@code IntakeLog})의 외래 키 참조를 보존한다.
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

	// 복용 요일이 생략되거나 비어 있을 때 기본으로 적용하는 전체 요일 마스크 상수이다.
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

	// TIME_SLOT 유형에서만 값을 유지하며, EXACT_TIME과 INTERVAL_HOURS 유형에서는 null로 정규화한다.
	@Enumerated(EnumType.STRING)
	@Column(name = "time_slot", length = 30)
	private TimeSlot timeSlot;

	@Enumerated(EnumType.STRING)
	@Column(name = "meal_timing", nullable = false, length = 30)
	private MealTiming mealTiming = MealTiming.ANYTIME;

	// TIME_SLOT 자동 계산 결과 또는 사용자가 지정한 절대·초회 복용 시각이다.
	@Column(name = "planned_time", nullable = false)
	private LocalTime plannedTime;

	// INTERVAL_HOURS 유형에서만 1~24 범위의 반복 간격(시간)을 저장하며, 그 외 유형에서는 null이다.
	@Column(name = "interval_hours")
	private Integer intervalHours;

	// 복용 요일을 표준 순서(MON~SUN)의 쉼표 구분 문자열로 저장한다.
	@Column(name = "days_of_week_mask", nullable = false, length = 50)
	private String daysOfWeekMask = ALL_DAYS_MASK;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	// 복용 종료일(해당 일자 포함)이며, null이면 종료 기한 없는 무기한 복용 스케줄을 의미한다.
	@Column(name = "end_date")
	private LocalDate endDate;

	@Column(name = "alarm_enabled", nullable = false)
	private boolean alarmEnabled = true;

	// 소프트 삭제(비활성화) 플래그이며, false여도 과거 IntakeLog 참조 무결성은 유지한다.
	@Column(name = "active", nullable = false)
	private boolean active = true;

	/**
	 * 하이브리드 복약 스케줄 엔티티를 생성한다.
	 *
	 * <p>{@code scheduleType}({@link ScheduleType#TIME_SLOT}), {@code mealTiming}({@link MealTiming#ANYTIME}),
	 * {@code daysOfWeekMask}({@link #ALL_DAYS_MASK}), {@code alarmEnabled}({@code true}), {@code active}({@code true})가
	 * {@code null}이거나 공백이면 도메인 기본값으로 초기화한다.
	 */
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
	 * 정규화가 완료된 복약 스케줄 설정을 엔티티에 반영한다.
	 *
	 * <p>유형 전환 시 이전 유형 전용 값을 지우고 종료일 해제를 허용하기 위해 {@code timeSlot}, {@code intervalHours},
	 * {@code endDate}는 {@code null}을 그대로 대입한다. 그 외 필드({@code scheduleType}, {@code mealTiming},
	 * {@code plannedTime}, {@code daysOfWeekMask}, {@code startDate}, {@code alarmEnabled}, {@code active})는
	 * {@code null}(또는 공백)이면 기존 값을 유지한다.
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
	 * 스케줄을 비활성화({@code active = false})하여 이후 복약 로그 생성과 알림 대상에서 제외한다.
	 */
	public void deactivate() {
		this.active = false;
	}
}
