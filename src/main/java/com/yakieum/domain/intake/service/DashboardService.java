package com.yakieum.domain.intake.service;

import com.yakieum.domain.intake.dto.DashboardProfileSummaryResponse;
import com.yakieum.domain.intake.dto.DashboardTodayResponse;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.event.SchedulerDueCacheInvalidationEvent;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가족 전체 오늘 복약 대시보드 통합 조회 서비스 (SRS.md 5.11절 F7, API_SPEC.md 11.1절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");

	private final UserRepository userRepository;
	private final ProfileRepository profileRepository;
	private final ProfileShareRepository profileShareRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final IntakeScheduleRepository intakeScheduleRepository;
	private final MedicationRepository medicationRepository;
	private final NotificationLogRepository notificationLogRepository;
	private final ScheduleTimeCalculator scheduleTimeCalculator;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 인증 사용자가 소유(OWNER)하거나 공유 수락(ACCEPTED)한 전체 프로필의 지정 일자 복약 현황을 단일 요청으로 집계 반환한다.
	 */
	@Transactional
	public DashboardTodayResponse getTodayDashboard(Long userId, LocalDate date) {
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		ZoneId userZoneId = user.resolveZoneId();
		LocalDate targetDate = date != null ? date : LocalDate.now(userZoneId);
		long unreadNotificationCount = notificationLogRepository.countByRecipientUserIdAndReadFalse(userId);

		List<AccessibleProfile> accessibleProfiles = resolveAccessibleProfiles(userId);
		if (accessibleProfiles.isEmpty()) {
			return new DashboardTodayResponse(
					targetDate,
					0,
					0,
					0,
					unreadNotificationCount,
					List.of()
			);
		}

		List<Long> profileIds = accessibleProfiles.stream()
				.map(ap -> ap.profile().getId())
				.toList();

		List<IntakeLog> existingLogs = intakeLogRepository
				.findAllWithProfileAndScheduleByProfileIdInAndScheduledDate(profileIds, targetDate);

		Map<Long, List<IntakeLog>> logsByProfileId = new HashMap<>();
		Set<Long> existingScheduleIds = new HashSet<>();
		for (IntakeLog log : existingLogs) {
			logsByProfileId
					.computeIfAbsent(log.getProfile().getId(), ignored -> new ArrayList<>())
					.add(log);
			if (log.getSchedule() != null && log.getSchedule().getId() != null) {
				existingScheduleIds.add(log.getSchedule().getId());
			}
		}

		materializeMissingLogsIfNeeded(accessibleProfiles, targetDate, existingScheduleIds, logsByProfileId);

		Map<Long, Integer> lowStockCountByProfileId = loadLowStockCounts(profileIds);

		List<DashboardProfileSummaryResponse> profileSummaries = new ArrayList<>(accessibleProfiles.size());
		int totalPendingCount = 0;
		int totalMissedCount = 0;

		for (AccessibleProfile accessible : accessibleProfiles) {
			Profile profile = accessible.profile();
			List<IntakeLog> profileLogs = logsByProfileId.getOrDefault(profile.getId(), List.of());
			int lowStockCount = lowStockCountByProfileId.getOrDefault(profile.getId(), 0);

			DashboardProfileSummaryResponse summary = buildProfileSummary(
					profile,
					accessible.accessRole(),
					profileLogs,
					lowStockCount
			);
			profileSummaries.add(summary);
			totalPendingCount += summary.pendingCount() + summary.snoozedCount();
			totalMissedCount += summary.missedCount();
		}

		return new DashboardTodayResponse(
				targetDate,
				profileSummaries.size(),
				totalPendingCount,
				totalMissedCount,
				unreadNotificationCount,
				profileSummaries
		);
	}

	private List<AccessibleProfile> resolveAccessibleProfiles(Long userId) {
		List<Profile> ownedProfiles = profileRepository.findAllWithOwnerByOwnerUserIdOrderByIdAsc(userId);
		List<ProfileShare> acceptedShares = profileShareRepository
				.findAllWithProfileBySharedUserIdAndStatus(userId, ShareStatus.ACCEPTED);

		List<AccessibleProfile> result = new ArrayList<>(ownedProfiles.size() + acceptedShares.size());
		Set<Long> seenProfileIds = new HashSet<>();

		for (Profile owned : ownedProfiles) {
			if (seenProfileIds.add(owned.getId())) {
				result.add(new AccessibleProfile(owned, ProfileRole.OWNER));
			}
		}

		for (ProfileShare share : acceptedShares) {
			Profile sharedProfile = share.getProfile();
			if (sharedProfile != null && seenProfileIds.add(sharedProfile.getId())) {
				result.add(new AccessibleProfile(sharedProfile, ProfileRole.fromShareRole(share.getShareRole())));
			}
		}

		result.sort(
				Comparator.comparingInt(DashboardService::sortPriority)
						.thenComparing(
								ap -> ap.profile().getId(),
								Comparator.nullsLast(Comparator.naturalOrder())
						)
		);
		return result;
	}

	private static int sortPriority(AccessibleProfile accessible) {
		if (accessible.accessRole() == ProfileRole.OWNER) {
			return accessible.profile().getRelationship() == RelationshipType.SELF ? 0 : 1;
		}
		return 2;
	}

	private void materializeMissingLogsIfNeeded(
			List<AccessibleProfile> accessibleProfiles,
			LocalDate targetDate,
			Set<Long> existingScheduleIds,
			Map<Long, List<IntakeLog>> logsByProfileId
	) {
		List<Long> eligibleProfileIds = new ArrayList<>();
		for (AccessibleProfile accessible : accessibleProfiles) {
			ZoneId profileZoneId = resolveProfileZoneId(accessible.profile());
			LocalDate profileToday = LocalDate.now(profileZoneId);
			if (!targetDate.isBefore(profileToday)) {
				eligibleProfileIds.add(accessible.profile().getId());
			}
		}

		if (eligibleProfileIds.isEmpty()) {
			return;
		}

		List<IntakeSchedule> activeSchedules = intakeScheduleRepository
				.findAllActiveWithProfileAndMedicationByProfileIdIn(eligibleProfileIds);
		if (activeSchedules.isEmpty()) {
			return;
		}

		List<IntakeLog> newLogs = new ArrayList<>();
		for (IntakeSchedule schedule : activeSchedules) {
			if (existingScheduleIds.contains(schedule.getId())) {
				continue;
			}
			if (!scheduleTimeCalculator.isScheduledOnDate(schedule, targetDate)) {
				continue;
			}

			ZoneId scheduleZoneId = resolveProfileZoneId(schedule.getProfile());
			OffsetDateTime scheduledDateTime = ZonedDateTime
					.of(targetDate, schedule.getPlannedTime(), scheduleZoneId)
					.toOffsetDateTime();

			IntakeLog newLog = IntakeLog.builder()
					.schedule(schedule)
					.profile(schedule.getProfile())
					.medication(schedule.getMedication())
					.scheduledDate(targetDate)
					.scheduledDateTime(scheduledDateTime)
					.status(IntakeStatus.PENDING)
					.build();

			newLogs.add(newLog);
			existingScheduleIds.add(schedule.getId());
		}

		if (!newLogs.isEmpty()) {
			List<IntakeLog> savedLogs = intakeLogRepository.saveAll(newLogs);
			for (IntakeLog saved : savedLogs) {
				logsByProfileId
						.computeIfAbsent(saved.getProfile().getId(), ignored -> new ArrayList<>())
						.add(saved);
			}
			if (applicationEventPublisher != null) {
				applicationEventPublisher.publishEvent(
						SchedulerDueCacheInvalidationEvent.of("dashboard-ondemand-materialize")
				);
			}
		}
	}

	private Map<Long, Integer> loadLowStockCounts(List<Long> profileIds) {
		List<Object[]> rows = medicationRepository.countLowStockActiveMedicationsByProfileIds(profileIds);
		Map<Long, Integer> counts = new HashMap<>();
		for (Object[] row : rows) {
			if (row == null || row.length < 2 || row[0] == null || row[1] == null) {
				continue;
			}
			Long profileId = ((Number) row[0]).longValue();
			int count = ((Number) row[1]).intValue();
			counts.put(profileId, count);
		}
		return counts;
	}

	private DashboardProfileSummaryResponse buildProfileSummary(
			Profile profile,
			ProfileRole accessRole,
			List<IntakeLog> logs,
			int lowStockMedicationCount
	) {
		int totalCount = logs.size();
		int takenCount = 0;
		int pendingCount = 0;
		int snoozedCount = 0;
		int missedCount = 0;
		int skippedCount = 0;
		OffsetDateTime nextPendingTime = null;

		for (IntakeLog log : logs) {
			IntakeStatus status = log.getStatus();
			switch (status) {
				case TAKEN -> takenCount++;
				case PENDING -> {
					pendingCount++;
					nextPendingTime = earliest(nextPendingTime, log.getScheduledDateTime());
				}
				case SNOOZED -> {
					snoozedCount++;
					nextPendingTime = earliest(nextPendingTime, log.getScheduledDateTime());
				}
				case MISSED -> missedCount++;
				case SKIPPED -> skippedCount++;
			}
		}

		double adherenceRate = calculateAdherenceRate(takenCount, totalCount);

		return new DashboardProfileSummaryResponse(
				profile.getId(),
				profile.getName(),
				profile.getRelationship(),
				profile.getProfileImageUrl(),
				accessRole,
				totalCount,
				takenCount,
				pendingCount,
				snoozedCount,
				missedCount,
				skippedCount,
				adherenceRate,
				nextPendingTime,
				lowStockMedicationCount
		);
	}

	private static OffsetDateTime earliest(OffsetDateTime current, OffsetDateTime candidate) {
		if (candidate == null) {
			return current;
		}
		if (current == null || candidate.isBefore(current)) {
			return candidate;
		}
		return current;
	}

	private static double calculateAdherenceRate(int takenCount, int totalCount) {
		if (totalCount <= 0) {
			return 0.0;
		}
		return Math.round((takenCount * 1000.0) / totalCount) / 10.0;
	}

	private static ZoneId resolveProfileZoneId(Profile profile) {
		if (profile != null && profile.getOwnerUser() != null) {
			return profile.getOwnerUser().resolveZoneId();
		}
		return DEFAULT_ZONE_ID;
	}

	private record AccessibleProfile(Profile profile, ProfileRole accessRole) {
	}
}
