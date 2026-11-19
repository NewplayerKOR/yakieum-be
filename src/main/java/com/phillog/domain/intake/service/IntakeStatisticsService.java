package com.phillog.domain.intake.service;

import com.phillog.domain.intake.dto.AdherenceStatisticsResponse;
import com.phillog.domain.intake.dto.DailyCalendarBadge;
import com.phillog.domain.intake.dto.IntakeInsightsResponse;
import com.phillog.domain.intake.dto.MedicationAdherenceResponse;
import com.phillog.domain.intake.dto.MonthlyCalendarDayResponse;
import com.phillog.domain.intake.dto.MonthlyIntakeCalendarResponse;
import com.phillog.domain.intake.dto.TimeSlotInsightResponse;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필별 월간 복약 캘린더 요약, 기간별 복약 순응도 통계 리포트 및 스트릭·취약 시간대 인사이트 서비스 (API_SPEC.md 9.4~9.5, 13.2절).
 */
@Service
@Transactional(readOnly = true)
public class IntakeStatisticsService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	private static final int DEFAULT_INSIGHT_DAYS = 30;
	private static final long MAX_INSIGHT_DAYS = 365L;
	private static final String SLOT_OTHER = "OTHER";
	private static final List<String> SLOT_ORDER = List.of(
			TimeSlot.MORNING.name(),
			TimeSlot.LUNCH.name(),
			TimeSlot.DINNER.name(),
			TimeSlot.BEDTIME.name(),
			SLOT_OTHER
	);

	private final IntakeLogRepository intakeLogRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final UserRepository userRepository;

	@Autowired
	public IntakeStatisticsService(
			IntakeLogRepository intakeLogRepository,
			ProfileAccessValidator profileAccessValidator,
			UserRepository userRepository
	) {
		this.intakeLogRepository = intakeLogRepository;
		this.profileAccessValidator = profileAccessValidator;
		this.userRepository = userRepository;
	}

	/**
	 * 기존 2-인자 단위 테스트 호환용 생성자.
	 */
	public IntakeStatisticsService(
			IntakeLogRepository intakeLogRepository,
			ProfileAccessValidator profileAccessValidator
	) {
		this(intakeLogRepository, profileAccessValidator, null);
	}

	/**
	 * 지정된 연·월의 1일~말일까지 일자별 복약 달성 요약(캘린더)을 조회한다.
	 */
	public MonthlyIntakeCalendarResponse getMonthlyCalendar(Long userId, Long profileId, int year, int month) {
		profileAccessValidator.validateViewerOrAbove(profileId, userId);

		if (year < 2000 || year > 2100) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "연도(year)는 2000부터 2100 사이여야 합니다.");
		}
		if (month < 1 || month > 12) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "월(month)은 1부터 12 사이여야 합니다.");
		}

		YearMonth yearMonth = YearMonth.of(year, month);
		LocalDate startDate = yearMonth.atDay(1);
		LocalDate endDate = yearMonth.atEndOfMonth();

		Map<LocalDate, List<IntakeLog>> logsByDate = intakeLogRepository
				.findAllWithMedicationByProfileIdAndScheduledDateBetween(profileId, startDate, endDate)
				.stream()
				.collect(Collectors.groupingBy(IntakeLog::getScheduledDate));

		List<MonthlyCalendarDayResponse> days = new ArrayList<>(yearMonth.lengthOfMonth());
		for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
			List<IntakeLog> dayLogs = logsByDate.getOrDefault(date, List.of());
			days.add(buildCalendarDay(date, dayLogs));
		}

		return new MonthlyIntakeCalendarResponse(profileId, year, month, days);
	}

	/**
	 * 지정된 기간(startDate~endDate)의 전체 및 약물별 복약 순응도 통계 리포트를 조회한다.
	 */
	public AdherenceStatisticsResponse getAdherenceStatistics(
			Long userId,
			Long profileId,
			LocalDate startDate,
			LocalDate endDate
	) {
		profileAccessValidator.validateViewerOrAbove(profileId, userId);

		if (startDate == null || endDate == null) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "조회 시작일과 종료일은 필수입니다.");
		}
		if (endDate.isBefore(startDate)) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "종료일은 시작일 이후여야 합니다.");
		}

		List<IntakeLog> logs = intakeLogRepository
				.findAllWithMedicationByProfileIdAndScheduledDateBetween(profileId, startDate, endDate);

		int totalScheduledCount = logs.size();
		int takenCount = 0;
		int missedCount = 0;
		int skippedCount = 0;

		Map<Long, MedicationAccumulator> medicationMap = new LinkedHashMap<>();
		for (IntakeLog log : logs) {
			IntakeStatus status = log.getStatus();
			if (status == IntakeStatus.TAKEN) {
				takenCount++;
			} else if (status == IntakeStatus.MISSED) {
				missedCount++;
			} else if (status == IntakeStatus.SKIPPED) {
				skippedCount++;
			}

			Long medicationId = log.getMedication().getId();
			MedicationAccumulator acc = medicationMap.computeIfAbsent(
					medicationId,
					id -> new MedicationAccumulator(
							id,
							log.getMedication().getDisplayName(),
							log.getMedication().getGroupName()
					)
			);
			acc.record(status);
		}

		List<MedicationAdherenceResponse> byMedication = medicationMap.values().stream()
				.sorted(Comparator.comparing(MedicationAccumulator::medicationId))
				.map(MedicationAccumulator::toResponse)
				.toList();

		double overallAdherenceRate = calculateAdherenceRate(takenCount, totalScheduledCount);

		return new AdherenceStatisticsResponse(
				profileId,
				startDate,
				endDate,
				overallAdherenceRate,
				totalScheduledCount,
				takenCount,
				missedCount,
				skippedCount,
				byMedication
		);
	}

	/**
	 * 지정 기간(기본 최근 30일, 최대 365일)의 연속 복약 달성일(Streak) 및 시간대 슬롯별 취약 패턴 인사이트를 조회한다.
	 */
	public IntakeInsightsResponse getInsights(
			Long userId,
			Long profileId,
			LocalDate startDate,
			LocalDate endDate
	) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		ZoneId zoneId = resolveZoneId(userId, profile);
		LocalDate today = LocalDate.now(zoneId);

		LocalDate effectiveEndDate = endDate != null ? endDate : today;
		LocalDate effectiveStartDate = startDate != null
				? startDate
				: effectiveEndDate.minusDays(DEFAULT_INSIGHT_DAYS - 1L);

		if (effectiveEndDate.isBefore(effectiveStartDate)) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "종료일은 시작일 이후여야 합니다.");
		}
		long inclusiveDays = ChronoUnit.DAYS.between(effectiveStartDate, effectiveEndDate) + 1L;
		if (inclusiveDays > MAX_INSIGHT_DAYS) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"인사이트 조회 기간은 최대 365일까지 가능합니다."
			);
		}

		List<IntakeLog> logs = intakeLogRepository
				.findAllWithScheduleByProfileIdAndScheduledDateBetween(profileId, effectiveStartDate, effectiveEndDate);
		if (logs == null) {
			logs = List.of();
		}

		Map<LocalDate, List<IntakeLog>> logsByDate = logs.stream()
				.collect(Collectors.groupingBy(IntakeLog::getScheduledDate));

		int currentStreakDays = calculateCurrentStreak(effectiveStartDate, effectiveEndDate, today, logsByDate);
		int longestStreakDays = calculateLongestStreak(effectiveStartDate, effectiveEndDate, logsByDate);

		Map<String, TimeSlotAccumulator> slotMap = new LinkedHashMap<>();
		for (String slot : SLOT_ORDER) {
			slotMap.put(slot, new TimeSlotAccumulator(slot));
		}
		for (IntakeLog log : logs) {
			String slotKey = resolveTimeSlotKey(log);
			slotMap.computeIfAbsent(slotKey, TimeSlotAccumulator::new).record(log.getStatus());
		}

		List<TimeSlotInsightResponse> byTimeSlot = slotMap.values().stream()
				.filter(acc -> acc.totalCount() > 0)
				.map(TimeSlotAccumulator::toResponse)
				.toList();

		String weakestTimeSlot = byTimeSlot.stream()
				.min(Comparator.comparingDouble(TimeSlotInsightResponse::adherenceRate)
						.thenComparing(Comparator.comparingInt(TimeSlotInsightResponse::missedCount).reversed())
						.thenComparingInt(slot -> slotOrderIndex(slot.timeSlot())))
				.map(TimeSlotInsightResponse::timeSlot)
				.orElse(null);

		return new IntakeInsightsResponse(
				profileId,
				effectiveStartDate,
				effectiveEndDate,
				currentStreakDays,
				longestStreakDays,
				weakestTimeSlot,
				byTimeSlot
		);
	}

	private int calculateCurrentStreak(
			LocalDate startDate,
			LocalDate endDate,
			LocalDate today,
			Map<LocalDate, List<IntakeLog>> logsByDate
	) {
		LocalDate anchor = endDate.isAfter(today) ? today : endDate;
		if (anchor.equals(today) && !isAchievedDay(logsByDate.get(today))) {
			anchor = today.minusDays(1);
		}

		int streak = 0;
		LocalDate cursor = anchor;
		while (!cursor.isBefore(startDate) && isAchievedDay(logsByDate.get(cursor))) {
			streak++;
			cursor = cursor.minusDays(1);
		}
		return streak;
	}

	private int calculateLongestStreak(
			LocalDate startDate,
			LocalDate endDate,
			Map<LocalDate, List<IntakeLog>> logsByDate
	) {
		int longest = 0;
		int running = 0;
		for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
			if (isAchievedDay(logsByDate.get(date))) {
				running++;
				if (running > longest) {
					longest = running;
				}
			} else {
				running = 0;
			}
		}
		return longest;
	}

	private static boolean isAchievedDay(List<IntakeLog> dayLogs) {
		if (dayLogs == null || dayLogs.isEmpty()) {
			return false;
		}
		for (IntakeLog log : dayLogs) {
			if (log.getStatus() != IntakeStatus.TAKEN) {
				return false;
			}
		}
		return true;
	}

	private static String resolveTimeSlotKey(IntakeLog log) {
		if (log.getSchedule() != null && log.getSchedule().getTimeSlot() != null) {
			return log.getSchedule().getTimeSlot().name();
		}
		return SLOT_OTHER;
	}

	private static int slotOrderIndex(String timeSlot) {
		int idx = SLOT_ORDER.indexOf(timeSlot);
		return idx >= 0 ? idx : SLOT_ORDER.size();
	}

	private ZoneId resolveZoneId(Long userId, Profile profile) {
		if (userId != null && userRepository != null) {
			ZoneId requesterZone = userRepository.findById(userId)
					.map(User::resolveZoneId)
					.orElse(null);
			if (requesterZone != null) {
				return requesterZone;
			}
		}
		if (profile != null && profile.getOwnerUser() != null) {
			return profile.getOwnerUser().resolveZoneId();
		}
		return DEFAULT_ZONE_ID;
	}

	private MonthlyCalendarDayResponse buildCalendarDay(LocalDate date, List<IntakeLog> dayLogs) {
		int totalCount = dayLogs.size();
		int takenCount = 0;
		int missedCount = 0;
		int skippedCount = 0;

		for (IntakeLog log : dayLogs) {
			switch (log.getStatus()) {
				case TAKEN -> takenCount++;
				case MISSED -> missedCount++;
				case SKIPPED -> skippedCount++;
				case PENDING, SNOOZED -> {
					// 진행 중 상태는 totalCount에만 포함
				}
			}
		}

		DailyCalendarBadge badge = resolveDailyBadge(totalCount, takenCount, missedCount);
		double adherenceRate = calculateAdherenceRate(takenCount, totalCount);

		return new MonthlyCalendarDayResponse(
				date,
				totalCount,
				takenCount,
				missedCount,
				skippedCount,
				adherenceRate,
				badge
		);
	}

	private DailyCalendarBadge resolveDailyBadge(int totalCount, int takenCount, int missedCount) {
		if (totalCount == 0) {
			return DailyCalendarBadge.NONE;
		}
		if (missedCount > 0) {
			return DailyCalendarBadge.HAS_MISSED;
		}
		if (takenCount == totalCount) {
			return DailyCalendarBadge.ALL_TAKEN;
		}
		return DailyCalendarBadge.PARTIAL;
	}

	private static double calculateAdherenceRate(int takenCount, int totalCount) {
		if (totalCount <= 0) {
			return 0.0;
		}
		return Math.round((takenCount * 1000.0) / totalCount) / 10.0;
	}

	private static final class MedicationAccumulator {
		private final Long medicationId;
		private final String displayName;
		private final String groupName;
		private int totalCount;
		private int takenCount;
		private int missedCount;

		private MedicationAccumulator(Long medicationId, String displayName, String groupName) {
			this.medicationId = medicationId;
			this.displayName = displayName;
			this.groupName = groupName;
		}

		private Long medicationId() {
			return medicationId;
		}

		private void record(IntakeStatus status) {
			this.totalCount++;
			if (status == IntakeStatus.TAKEN) {
				this.takenCount++;
			} else if (status == IntakeStatus.MISSED) {
				this.missedCount++;
			}
		}

		private MedicationAdherenceResponse toResponse() {
			return new MedicationAdherenceResponse(
					medicationId,
					displayName,
					groupName,
					totalCount,
					takenCount,
					missedCount,
					calculateAdherenceRate(takenCount, totalCount)
			);
		}
	}

	private static final class TimeSlotAccumulator {
		private final String timeSlot;
		private int totalCount;
		private int takenCount;
		private int missedCount;
		private int skippedCount;

		private TimeSlotAccumulator(String timeSlot) {
			this.timeSlot = timeSlot;
		}

		private int totalCount() {
			return totalCount;
		}

		private void record(IntakeStatus status) {
			this.totalCount++;
			if (status == IntakeStatus.TAKEN) {
				this.takenCount++;
			} else if (status == IntakeStatus.MISSED) {
				this.missedCount++;
			} else if (status == IntakeStatus.SKIPPED) {
				this.skippedCount++;
			}
		}

		private TimeSlotInsightResponse toResponse() {
			return new TimeSlotInsightResponse(
					timeSlot,
					totalCount,
					takenCount,
					missedCount,
					skippedCount,
					calculateAdherenceRate(takenCount, totalCount),
					calculateAdherenceRate(missedCount, totalCount)
			);
		}
	}
}
