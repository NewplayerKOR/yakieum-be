package com.phillog.domain.intake.service;

import com.phillog.domain.intake.dto.AdherenceStatisticsResponse;
import com.phillog.domain.intake.dto.DailyCalendarBadge;
import com.phillog.domain.intake.dto.MedicationAdherenceResponse;
import com.phillog.domain.intake.dto.MonthlyCalendarDayResponse;
import com.phillog.domain.intake.dto.MonthlyIntakeCalendarResponse;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필별 월간 복약 캘린더 요약 및 기간별 복약 순응도 통계 리포트 서비스 (API_SPEC.md 9.4~9.5절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntakeStatisticsService {

	private final IntakeLogRepository intakeLogRepository;
	private final ProfileAccessValidator profileAccessValidator;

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
}
