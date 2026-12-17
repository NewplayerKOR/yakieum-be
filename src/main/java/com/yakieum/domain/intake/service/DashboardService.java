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
 * 가족 전체 오늘 복약 대시보드 통합 조회 서비스이다 (SRS.md 5.11절 F7, API_SPEC.md 11.1절).
 *
 * <p>인증 사용자가 소유({@code OWNER})하거나 공유 수락({@code ACCEPTED})한 전체 프로필의 당일 복약 현황,
 * 소진 임박 약물 수, 미읽음 알림 수를 프로필별 반복 조회(N+1) 없이 배치 쿼리로 일괄 집계해 반환한다.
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
	 * 인증 사용자가 소유({@code OWNER})하거나 공유 수락({@code ACCEPTED})한 전체 프로필의 지정 일자 복약 현황을
	 * 단일 요청으로 집계 반환한다.
	 *
	 * <p>기존 복약 로그 조회, 누락 스케줄 On-Demand 보정 생성, 소진 임박 약물 수 집계를 모두
	 * {@code profileIds} 기반 배치 쿼리로 수행해 N+1 쿼리를 차단한다. 전체 {@code totalPendingCount}에는
	 * 미체크({@code PENDING})와 다시 알림 대기({@code SNOOZED}) 건수를 합산한다.
	 *
	 * @param userId 대시보드를 조회하는 인증 회원 ID
	 * @param date 조회할 기준 일자({@code null}이면 요청자 타임존 기준 오늘 적용)
	 * @return 전체 프로필 합계, 미읽음 알림 수, 정렬된 프로필별 복약 요약 응답 DTO
	 * @throws BusinessException 인증 회원을 찾을 수 없으면 예외를 발생시킨다.
	 */
	@Transactional
	public DashboardTodayResponse getTodayDashboard(Long userId, LocalDate date) {
		// 1. 요청자 타임존 기준 대상 일자·미읽음 알림 수를 조회하고 접근 가능한 프로필을 우선순위순으로 확정한다.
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

		// 2. 전체 프로필의 당일 기존 복약 로그를 단일 IN 쿼리로 일괄 로딩해 프로필별 맵과 기생성 스케줄 집합을 구성한다.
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

		// 3. 오늘 이후 일자 대상 프로필의 미생성 활성 스케줄을 On-Demand 일괄 보정 생성한다.
		materializeMissingLogsIfNeeded(accessibleProfiles, targetDate, existingScheduleIds, logsByProfileId);

		// 4. 소진 임박 약물 수를 단일 GROUP BY 쿼리로 일괄 집계해 프로필별 요약과 전체 합계를 조립한다.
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

	/**
	 * 소유 프로필({@code OWNER})과 공유 수락 프로필({@code ACCEPTED})을 중복 제거해 수집하고 대시보드 노출 순서대로 정렬한다.
	 *
	 * <p>동일 프로필이 소유·공유 목록에 모두 존재하더라도 소유 목록을 먼저 등록해 {@code OWNER} 권한이 유지되도록 하며,
	 * 본인 소유({@code SELF}) -> 가족 소유 -> 공유받은 프로필 순, 동일 그룹 내 {@code profile.id} 오름차순으로 정렬한다.
	 */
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

	/**
	 * 대시보드 카드 정렬 우선순위 가중치를 반환한다({@code 0}: 본인 소유, {@code 1}: 가족 소유, {@code 2}: 공유받은 프로필).
	 */
	private static int sortPriority(AccessibleProfile accessible) {
		if (accessible.accessRole() == ProfileRole.OWNER) {
			return accessible.profile().getRelationship() == RelationshipType.SELF ? 0 : 1;
		}
		return 2;
	}

	/**
	 * 각 프로필 소유자 타임존 기준 {@code targetDate >= profileToday}인 프로필만 선별해
	 * 미생성 활성 스케줄의 {@link IntakeLog}를 단일 배치 조회 및 {@code saveAll}로 On-Demand 보정 생성한다.
	 *
	 * <p>과거 일자에 해당하는 프로필은 기존 이력 보존을 위해 제외하며, 신규 로그가 생성되면
	 * 스케줄러 Smart Gate 캐시 무효화 이벤트를 발행한다.
	 */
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

	/**
	 * 다수 프로필의 소진 임박 활성 약물 개수를 단일 {@code GROUP BY} 쿼리로 일괄 조회해 {@code profileId -> count} 맵으로 변환한다.
	 */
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

	/**
	 * 단일 프로필의 복약 로그 목록을 상태별로 집계하고, 남은 미체크({@code PENDING}, {@code SNOOZED}) 중
	 * 가장 이른 복용 예정 시각({@code nextPendingTime})과 순응도를 계산해 대시보드 카드 요약을 생성한다.
	 */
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

	/**
	 * 분모({@code totalCount})가 0 이하일 때 0 나눗셈을 방어해 {@code 0.0}을 반환하고, 백분율을 소수 첫째 자리까지 반올림한다.
	 */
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

	/**
	 * 프로필 엔티티와 요청 회원의 해당 프로필 접근 권한({@link ProfileRole})을 함께 전달하는 내부 레코드이다.
	 */
	private record AccessibleProfile(Profile profile, ProfileRole accessRole) {
	}
}
