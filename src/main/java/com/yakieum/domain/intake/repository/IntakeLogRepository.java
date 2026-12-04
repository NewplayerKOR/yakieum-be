package com.yakieum.domain.intake.repository;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 일일 복약 기록(IntakeLog) 데이터 접근 Repository.
 * QueryDSL을 배제하고 표준 쿼리 메서드, @Query(JOIN FETCH), JpaSpecificationExecutor를 활용한다.
 */
public interface IntakeLogRepository extends JpaRepository<IntakeLog, Long>, JpaSpecificationExecutor<IntakeLog> {

	/**
	 * 자정 배치 등 대량 선생성 시 N+1 존재 여부 조회를 제거하기 위한 (scheduleId, scheduledDate) 복합 키 프로젝션.
	 */
	record ScheduleDateKey(Long scheduleId, LocalDate scheduledDate) {
	}

	/**
	 * Smart Gate 다음 미복용 마감 시각 계산용 경량 스칼라 프로젝션 (PostgreSQL/H2 이식성 보장).
	 */
	record PendingMissedDeadlineProjection(OffsetDateTime scheduledDateTime, int missedThresholdMinutes) {
	}

	boolean existsByScheduleIdAndScheduledDate(Long scheduleId, LocalDate scheduledDate);

	@Query("""
			SELECT new com.yakieum.domain.intake.repository.IntakeLogRepository$ScheduleDateKey(
				l.schedule.id, l.scheduledDate
			)
			FROM IntakeLog l
			WHERE l.scheduledDate IN :scheduledDates
			""")
	List<ScheduleDateKey> findExistingScheduleDateKeysByScheduledDateIn(
			@Param("scheduledDates") Collection<LocalDate> scheduledDates
	);

	Optional<IntakeLog> findByScheduleIdAndScheduledDate(Long scheduleId, LocalDate scheduledDate);

	void deleteByProfileId(Long profileId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE IntakeLog l
			SET l.checkedByUser = NULL
			WHERE l.checkedByUser.id = :userId
			""")
	int clearCheckedByUserId(@Param("userId") Long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT l
			FROM IntakeLog l
			WHERE l.id = :logId
			  AND l.profile.id = :profileId
			""")
	Optional<IntakeLog> findByIdAndProfileIdForUpdate(
			@Param("logId") Long logId,
			@Param("profileId") Long profileId
	);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT l
			FROM IntakeLog l
			WHERE l.id IN :logIds
			  AND l.profile.id = :profileId
			ORDER BY l.id ASC
			""")
	List<IntakeLog> findAllByIdInAndProfileIdOrderByIdAscForUpdate(
			@Param("logIds") Collection<Long> logIds,
			@Param("profileId") Long profileId
	);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.medication m
			JOIN FETCH l.schedule s
			LEFT JOIN FETCH l.checkedByUser u
			WHERE l.id IN :logIds
			  AND l.profile.id = :profileId
			""")
	List<IntakeLog> findAllWithDetailsByIdInAndProfileId(
			@Param("logIds") Collection<Long> logIds,
			@Param("profileId") Long profileId
	);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.medication m
			JOIN FETCH l.schedule s
			LEFT JOIN FETCH l.checkedByUser u
			WHERE l.profile.id = :profileId
			  AND l.scheduledDate = :scheduledDate
			ORDER BY l.scheduledDateTime ASC, l.id ASC
			""")
	List<IntakeLog> findAllWithDetailsByProfileIdAndScheduledDate(
			@Param("profileId") Long profileId,
			@Param("scheduledDate") LocalDate scheduledDate
	);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.medication m
			JOIN FETCH l.schedule s
			LEFT JOIN FETCH l.checkedByUser u
			WHERE l.id = :logId
			  AND l.profile.id = :profileId
			""")
	Optional<IntakeLog> findWithDetailsByIdAndProfileId(
			@Param("logId") Long logId,
			@Param("profileId") Long profileId
	);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.schedule s
			JOIN FETCH l.profile p
			JOIN FETCH p.ownerUser u
			JOIN FETCH l.medication m
			WHERE l.status = com.yakieum.domain.intake.entity.IntakeStatus.PENDING
			  AND l.reminderSent = false
			  AND s.alarmEnabled = true
			  AND s.active = true
			  AND l.scheduledDateTime BETWEEN :fromTime AND :toTime
			ORDER BY l.scheduledDateTime ASC, l.id ASC
			""")
	List<IntakeLog> findPendingDueForReminder(
			@Param("fromTime") OffsetDateTime fromTime,
			@Param("toTime") OffsetDateTime toTime
	);

	@Query("""
			SELECT MIN(l.scheduledDateTime)
			FROM IntakeLog l
			JOIN l.schedule s
			WHERE l.status = com.yakieum.domain.intake.entity.IntakeStatus.PENDING
			  AND l.reminderSent = false
			  AND s.alarmEnabled = true
			  AND s.active = true
			  AND l.scheduledDateTime >= :fromTime
			""")
	OffsetDateTime findEarliestPendingReminderTime(@Param("fromTime") OffsetDateTime fromTime);

	@Query("""
			SELECT MIN(l.nextSnoozeAt)
			FROM IntakeLog l
			WHERE l.status = com.yakieum.domain.intake.entity.IntakeStatus.SNOOZED
			  AND l.snoozeReminderSent = false
			  AND l.nextSnoozeAt IS NOT NULL
			""")
	OffsetDateTime findEarliestSnoozeReminderTime();

	@Query("""
			SELECT new com.yakieum.domain.intake.repository.IntakeLogRepository$PendingMissedDeadlineProjection(
				l.scheduledDateTime, p.missedThresholdMinutes
			)
			FROM IntakeLog l
			JOIN l.profile p
			WHERE l.status IN :statuses
			  AND l.scheduledDateTime < :upperBound
			""")
	List<PendingMissedDeadlineProjection> findPendingMissedDeadlinesBefore(
			@Param("statuses") Collection<IntakeStatus> statuses,
			@Param("upperBound") OffsetDateTime upperBound
	);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.profile p
			JOIN FETCH p.ownerUser u
			JOIN FETCH l.medication m
			WHERE l.status = com.yakieum.domain.intake.entity.IntakeStatus.SNOOZED
			  AND l.snoozeReminderSent = false
			  AND l.nextSnoozeAt IS NOT NULL
			  AND l.nextSnoozeAt <= :now
			ORDER BY l.nextSnoozeAt ASC, l.id ASC
			""")
	List<IntakeLog> findSnoozedDueForReminder(@Param("now") OffsetDateTime now);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.profile p
			JOIN FETCH p.ownerUser u
			JOIN FETCH l.medication m
			WHERE l.status IN :statuses
			  AND l.scheduledDateTime <= :thresholdTime
			""")
	List<IntakeLog> findAllByStatusInAndScheduledDateTimeBefore(
			@Param("statuses") Collection<IntakeStatus> statuses,
			@Param("thresholdTime") OffsetDateTime thresholdTime
	);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.medication m
			WHERE l.profile.id = :profileId
			  AND l.scheduledDate BETWEEN :startDate AND :endDate
			ORDER BY l.scheduledDate ASC, l.scheduledDateTime ASC, l.id ASC
			""")
	List<IntakeLog> findAllWithMedicationByProfileIdAndScheduledDateBetween(
			@Param("profileId") Long profileId,
			@Param("startDate") LocalDate startDate,
			@Param("endDate") LocalDate endDate
	);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.schedule s
			WHERE l.profile.id = :profileId
			  AND l.scheduledDate BETWEEN :startDate AND :endDate
			ORDER BY l.scheduledDate ASC, l.scheduledDateTime ASC, l.id ASC
			""")
	List<IntakeLog> findAllWithScheduleByProfileIdAndScheduledDateBetween(
			@Param("profileId") Long profileId,
			@Param("startDate") LocalDate startDate,
			@Param("endDate") LocalDate endDate
	);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.medication m
			JOIN FETCH l.schedule s
			LEFT JOIN FETCH l.checkedByUser u
			WHERE l.profile.id = :profileId
			  AND l.scheduledDate BETWEEN :startDate AND :endDate
			ORDER BY l.scheduledDate ASC, l.scheduledDateTime ASC, l.id ASC
			""")
	List<IntakeLog> findAllWithDetailsByProfileIdAndScheduledDateBetween(
			@Param("profileId") Long profileId,
			@Param("startDate") LocalDate startDate,
			@Param("endDate") LocalDate endDate
	);

	@Query("""
			SELECT l
			FROM IntakeLog l
			JOIN FETCH l.profile p
			JOIN FETCH l.schedule s
			WHERE l.profile.id IN :profileIds
			  AND l.scheduledDate = :scheduledDate
			ORDER BY p.id ASC, l.scheduledDateTime ASC, l.id ASC
			""")
	List<IntakeLog> findAllWithProfileAndScheduleByProfileIdInAndScheduledDate(
			@Param("profileIds") Collection<Long> profileIds,
			@Param("scheduledDate") LocalDate scheduledDate
	);
}
