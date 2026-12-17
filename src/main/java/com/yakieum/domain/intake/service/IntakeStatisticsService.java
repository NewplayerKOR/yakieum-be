package com.yakieum.domain.intake.service;

import com.yakieum.domain.intake.dto.AdherenceStatisticsResponse;
import com.yakieum.domain.intake.dto.DailyCalendarBadge;
import com.yakieum.domain.intake.dto.IntakeInsightsResponse;
import com.yakieum.domain.intake.dto.MedicationAdherenceResponse;
import com.yakieum.domain.intake.dto.MonthlyCalendarDayResponse;
import com.yakieum.domain.intake.dto.MonthlyIntakeCalendarResponse;
import com.yakieum.domain.intake.dto.TimeSlotInsightResponse;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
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
 * 프로필별 월간 복약 캘린더 요약, 기간별 전체·약물별 복약 순응도 통계 리포트 및
 * 연속 복약 달성일(Streak)·취약 시간대 인사이트를 집계하는 서비스이다 (API_SPEC.md 9.4~9.5, 13.2절).
 *
 * <p>모든 조회 메서드는 {@code VIEWER} 이상 권한을 검증하며, 분모({@code totalCount})가 0이면
 * 나눗셈 오류 없이 {@code 0.0}을 반환하고 백분율은 소수 첫째 자리까지 반올림한다.
 */
@Service
@Transactional(readOnly = true)
public class IntakeStatisticsService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	// 인사이트 기본 조회 일수(30일)와 과도한 메모리 집계를 막기 위한 최대 조회 일수(양 끝일 포함 365일) 상한이다.
	private static final int DEFAULT_INSIGHT_DAYS = 30;
	private static final long MAX_INSIGHT_DAYS = 365L;
	// 시간대 슬롯 미지정 스케줄을 묶는 폴백 키와 응답 정렬·동률 타이브레이커 기준 순서이다.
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
	 * {@link UserRepository} 없이 생성하는 기존 2-인자 단위 테스트 호환용 생성자이다.
	 */
	public IntakeStatisticsService(
			IntakeLogRepository intakeLogRepository,
			ProfileAccessValidator profileAccessValidator
	) {
		this(intakeLogRepository, profileAccessValidator, null);
	}

	/**
	 * 지정된 연({@code 2000}~{@code 2100})·월({@code 1}~{@code 12})의 1일부터 말일까지 일자별 복약 달성 요약을 조회한다.
	 *
	 * <p>복약 기록이 없는 날짜도 {@link DailyCalendarBadge#NONE} 항목으로 채워 월 전체 일수만큼 반환한다.
	 * 일자별 배지는 {@code NONE -> HAS_MISSED -> ALL_TAKEN -> PARTIAL} 우선순위로 판정한다.
	 *
	 * @param userId 조회를 요청하는 인증 회원 ID({@code VIEWER} 이상 권한 필요)
	 * @param profileId 대상 프로필 ID
	 * @param year 조회 연도(2000~2100)
	 * @param month 조회 월(1~12)
	 * @return 월 전체 일자별 달성 건수·순응도·배지 목록 응답 DTO
	 * @throws BusinessException 연·월 허용 범위를 벗어나면 예외를 발생시킨다.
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
	 * 지정된 기간({@code startDate}~{@code endDate}, 양 끝일 포함)의 전체 및 약물별 복약 순응도 통계 리포트를 조회한다.
	 *
	 * <p>{@code PENDING}·{@code SNOOZED}를 포함한 기간 내 전체 예정 로그 수를 분모로, {@code TAKEN} 건수를 분자로
	 * 순응도를 계산하며 약물별 통계는 {@code medicationId} 오름차순으로 정렬해 반환한다.
	 *
	 * @param userId 조회를 요청하는 인증 회원 ID({@code VIEWER} 이상 권한 필요)
	 * @param profileId 대상 프로필 ID
	 * @param startDate 조회 시작일(필수)
	 * @param endDate 조회 종료일(필수, 시작일 이후)
	 * @return 전체 및 약물별 순응도 통계 응답 DTO
	 * @throws BusinessException 기간이 누락되거나 종료일이 시작일보다 앞서면 예외를 발생시킨다.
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
	 * 지정 기간(생략 시 요청자 타임존 기준 최근 30일, 양 끝일 포함 최대 365일)의 연속 복약 달성일(Streak) 및
	 * 시간대 슬롯별 취약 패턴 인사이트를 조회한다.
	 *
	 * <p>{@code endDate}가 생략되면 요청자 타임존 기준 오늘을 사용하고, {@code startDate}가 생략되면
	 * {@code effectiveEndDate} 포함 30일 전({@code minusDays(29)})을 적용한다.
	 * 최취약 시간대({@code weakestTimeSlot})는 기록이 1건 이상 있는 슬롯 중 순응도 오름차순 -> 미복용 건수 내림차순 ->
	 * {@link #SLOT_ORDER} 순으로 선정하며, 기간 내 기록이 없으면 {@code null}을 반환한다.
	 *
	 * @param userId 조회를 요청하는 인증 회원 ID({@code VIEWER} 이상 권한 필요)
	 * @param profileId 대상 프로필 ID
	 * @param startDate 조회 시작일({@code null}이면 종료일 기준 최근 30일 자동 계산)
	 * @param endDate 조회 종료일({@code null}이면 요청자 타임존 기준 오늘 적용)
	 * @return 현재·최장 스트릭, 최취약 시간대, 시간대별 집계 응답 DTO
	 * @throws BusinessException 종료일이 시작일보다 앞서거나 조회 일수가 365일을 초과하면 예외를 발생시킨다.
	 */
	public IntakeInsightsResponse getInsights(
			Long userId,
			Long profileId,
			LocalDate startDate,
			LocalDate endDate
	) {
		// 1. 권한 검증 후 요청자 타임존 기준으로 기본 조회 구간과 최대 365일 경계 조건을 검증한다.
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

		// 2. 기간 내 로그와 스케줄을 일괄 로딩해 일자별 그룹을 구성하고 현재·최장 스트릭을 계산한다.
		List<IntakeLog> logs = intakeLogRepository
				.findAllWithScheduleByProfileIdAndScheduledDateBetween(profileId, effectiveStartDate, effectiveEndDate);
		if (logs == null) {
			logs = List.of();
		}

		Map<LocalDate, List<IntakeLog>> logsByDate = logs.stream()
				.collect(Collectors.groupingBy(IntakeLog::getScheduledDate));

		int currentStreakDays = calculateCurrentStreak(effectiveStartDate, effectiveEndDate, today, logsByDate);
		int longestStreakDays = calculateLongestStreak(effectiveStartDate, effectiveEndDate, logsByDate);

		// 3. 고정 슬롯 순서대로 시간대별 통계를 누적하고 기록이 있는 슬롯만 추려 최취약 시간대를 선정한다.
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

	/**
	 * 조회 종료일과 오늘 중 더 이른 날짜를 기준({@code anchor})으로 역산해 현재 연속 달성일을 계산한다.
	 *
	 * <p>기준일이 오늘이고 아직 오늘의 복약을 모두 끝내지 못한 상태라면, 전일({@code today - 1})까지
	 * 이어진 스트릭이 하루 도중에 0으로 끊기지 않도록 전일부터 역산을 시작한다.
	 */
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

	/**
	 * 조회 기간({@code startDate}~{@code endDate})을 순차 탐색해 기간 내 최장 연속 달성일을 계산한다.
	 */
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

	/**
	 * 해당 일자에 복약 예정 로그가 1건 이상 존재하고 모든 로그가 {@code TAKEN} 상태일 때만 달성일로 판정한다.
	 * 예정 로그가 아예 없는 날짜는 달성일로 인정하지 않으며 스트릭 연속성을 끊는다.
	 */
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

	/**
	 * 인사이트의 오늘 경계일 산출에 사용할 타임존을 요청자 -> 프로필 소유자 -> {@code Asia/Seoul} 순으로 결정한다.
	 */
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

	/**
	 * 하루치 복약 로그를 상태별로 집계해 캘린더 일자 응답을 생성한다.
	 */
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
					// 진행 중 상태는 개별 집계 필드에 포함하지 않고 분모인 totalCount에만 반영한다.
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

	/**
	 * 일자별 캘린더 배지를 {@code NONE -> HAS_MISSED -> ALL_TAKEN -> PARTIAL} 우선순위로 판정한다.
	 * 미복용({@code missedCount > 0})이 1건이라도 있으면 다른 상태 비율과 무관하게 {@code HAS_MISSED}가 우선한다.
	 */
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

	/**
	 * 분모({@code totalCount})가 0 이하일 때 0 나눗셈을 방어해 {@code 0.0}을 반환하고, 백분율을 소수 첫째 자리까지 반올림한다.
	 */
	private static double calculateAdherenceRate(int takenCount, int totalCount) {
		if (totalCount <= 0) {
			return 0.0;
		}
		return Math.round((takenCount * 1000.0) / totalCount) / 10.0;
	}

	/**
	 * 약물별 순응도 통계 집계를 위한 가변 누적기이다.
	 */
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

	/**
	 * 시간대 슬롯별 순응도·미복용률 인사이트 집계를 위한 가변 누적기이다.
	 */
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
