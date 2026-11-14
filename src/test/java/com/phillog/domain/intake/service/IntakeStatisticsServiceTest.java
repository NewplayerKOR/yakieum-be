package com.phillog.domain.intake.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.phillog.domain.intake.dto.AdherenceStatisticsResponse;
import com.phillog.domain.intake.dto.DailyCalendarBadge;
import com.phillog.domain.intake.dto.MonthlyCalendarDayResponse;
import com.phillog.domain.intake.dto.MonthlyIntakeCalendarResponse;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * IntakeStatisticsService 단위 테스트.
 */
class IntakeStatisticsServiceTest {

	private IntakeLogRepository intakeLogRepository;
	private ProfileAccessValidator profileAccessValidator;
	private IntakeStatisticsService statisticsService;

	private Profile profile;
	private Medication medA;
	private Medication medB;
	private IntakeSchedule schedule;

	@BeforeEach
	void setUp() {
		intakeLogRepository = mock(IntakeLogRepository.class);
		profileAccessValidator = mock(ProfileAccessValidator.class);
		statisticsService = new IntakeStatisticsService(intakeLogRepository, profileAccessValidator);

		User owner = User.builder().email("user@phillog.com").name("홍길동").authProvider(AuthProvider.LOCAL).build();
		ReflectionTestUtils.setField(owner, "id", 1L);

		profile = Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.build();
		ReflectionTestUtils.setField(profile, "id", 12L);

		medA = Medication.builder()
				.profile(profile)
				.displayName("타이레놀 500mg")
				.groupName("해열·진통약")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.build();
		ReflectionTestUtils.setField(medA, "id", 201L);

		medB = Medication.builder()
				.profile(profile)
				.displayName("혈압약")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.build();
		ReflectionTestUtils.setField(medB, "id", 202L);

		schedule = IntakeSchedule.builder()
				.profile(profile)
				.medication(medA)
				.scheduleType(ScheduleType.EXACT_TIME)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 11, 1))
				.build();

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, null));
	}

	@Test
	@DisplayName("월간 캘린더 조회 시 1일~말일까지 모든 날짜의 달성률과 배지(ALL_TAKEN/HAS_MISSED/PARTIAL/NONE)를 계산한다")
	void getMonthlyCalendarCalculatesBadgesAndRates() {
		LocalDate start = LocalDate.of(2026, 11, 1);
		LocalDate end = LocalDate.of(2026, 11, 30);

		List<IntakeLog> logs = List.of(
				createLog(LocalDate.of(2026, 11, 1), medA, IntakeStatus.TAKEN),
				createLog(LocalDate.of(2026, 11, 1), medB, IntakeStatus.TAKEN),
				createLog(LocalDate.of(2026, 11, 2), medA, IntakeStatus.TAKEN),
				createLog(LocalDate.of(2026, 11, 2), medA, IntakeStatus.TAKEN),
				createLog(LocalDate.of(2026, 11, 2), medB, IntakeStatus.MISSED),
				createLog(LocalDate.of(2026, 11, 3), medA, IntakeStatus.TAKEN),
				createLog(LocalDate.of(2026, 11, 3), medB, IntakeStatus.SKIPPED)
		);

		when(intakeLogRepository.findAllWithMedicationByProfileIdAndScheduledDateBetween(12L, start, end))
				.thenReturn(logs);

		MonthlyIntakeCalendarResponse response = statisticsService.getMonthlyCalendar(1L, 12L, 2026, 11);

		assertThat(response.days()).hasSize(30);

		MonthlyCalendarDayResponse day1 = response.days().get(0);
		assertThat(day1.dailyBadge()).isEqualTo(DailyCalendarBadge.ALL_TAKEN);
		assertThat(day1.adherenceRate()).isEqualTo(100.0);

		MonthlyCalendarDayResponse day2 = response.days().get(1);
		assertThat(day2.dailyBadge()).isEqualTo(DailyCalendarBadge.HAS_MISSED);
		assertThat(day2.adherenceRate()).isEqualTo(66.7);

		MonthlyCalendarDayResponse day3 = response.days().get(2);
		assertThat(day3.dailyBadge()).isEqualTo(DailyCalendarBadge.PARTIAL);
		assertThat(day3.adherenceRate()).isEqualTo(50.0);

		MonthlyCalendarDayResponse day4 = response.days().get(3);
		assertThat(day4.dailyBadge()).isEqualTo(DailyCalendarBadge.NONE);
		assertThat(day4.totalCount()).isZero();
	}

	@Test
	@DisplayName("기간별 복약 순응도 리포트 조회 시 전체 및 약물별 순응도를 정확히 집계한다")
	void getAdherenceStatisticsAggregatesOverallAndByMedication() {
		LocalDate start = LocalDate.of(2026, 11, 1);
		LocalDate end = LocalDate.of(2026, 11, 9);

		List<IntakeLog> logs = List.of(
				createLog(LocalDate.of(2026, 11, 1), medA, IntakeStatus.TAKEN),
				createLog(LocalDate.of(2026, 11, 2), medA, IntakeStatus.TAKEN),
				createLog(LocalDate.of(2026, 11, 1), medB, IntakeStatus.TAKEN),
				createLog(LocalDate.of(2026, 11, 2), medB, IntakeStatus.MISSED),
				createLog(LocalDate.of(2026, 11, 3), medB, IntakeStatus.SKIPPED)
		);

		when(intakeLogRepository.findAllWithMedicationByProfileIdAndScheduledDateBetween(12L, start, end))
				.thenReturn(logs);

		AdherenceStatisticsResponse response = statisticsService.getAdherenceStatistics(1L, 12L, start, end);

		assertThat(response.totalScheduledCount()).isEqualTo(5);
		assertThat(response.takenCount()).isEqualTo(3);
		assertThat(response.missedCount()).isEqualTo(1);
		assertThat(response.skippedCount()).isEqualTo(1);
		assertThat(response.overallAdherenceRate()).isEqualTo(60.0);

		assertThat(response.byMedication()).hasSize(2);
		assertThat(response.byMedication().get(0).medicationId()).isEqualTo(201L);
		assertThat(response.byMedication().get(0).groupName()).isEqualTo("해열·진통약");
		assertThat(response.byMedication().get(0).adherenceRate()).isEqualTo(100.0);
		assertThat(response.byMedication().get(1).medicationId()).isEqualTo(202L);
		assertThat(response.byMedication().get(1).groupName()).isNull();
		assertThat(response.byMedication().get(1).missedCount()).isEqualTo(1);
		assertThat(response.byMedication().get(1).adherenceRate()).isEqualTo(33.3);
	}

	@Test
	@DisplayName("잘못된 월(month) 또는 종료일이 시작일보다 빠르면 COMMON_INVALID_INPUT 예외가 발생한다")
	void invalidDateParametersThrowCommonInvalidInput() {
		assertThatThrownBy(() -> statisticsService.getMonthlyCalendar(1L, 12L, 2026, 13))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);

		assertThatThrownBy(() -> statisticsService.getAdherenceStatistics(
				1L, 12L, LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 1)))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);
	}

	private IntakeLog createLog(LocalDate date, Medication medication, IntakeStatus status) {
		return IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(date)
				.scheduledDateTime(OffsetDateTime.parse(date + "T08:00:00+09:00"))
				.status(status)
				.build();
	}
}
