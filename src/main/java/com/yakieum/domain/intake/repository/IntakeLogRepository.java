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
 * 일일 정기 복약 기록({@link IntakeLog})의 데이터 접근을 담당하는 Repository이다.
 *
 * <p>QueryDSL을 배제하고 표준 파생 쿼리, {@code @Query(JOIN FETCH)}, {@code JpaSpecificationExecutor}를 활용한다.
 * 비관적 쓰기 잠금({@code PESSIMISTIC_WRITE} / {@code FOR UPDATE}) 쿼리와 {@code JOIN FETCH} 조회 쿼리를
 * 의도적으로 분리한다. PostgreSQL은 {@code LEFT OUTER JOIN} 대상에 {@code FOR UPDATE}를 허용하지 않으며,
 * 잠금 쿼리에서 연관 {@code Medication}을 미리 {@code JOIN FETCH}하면 Hibernate 1차 캐시가 이후
 * {@code Medication} 행 잠금 시 최신 DB 잔여 수량을 무시해 Lost Update가 재발할 수 있기 때문이다.
 */
public interface IntakeLogRepository extends JpaRepository<IntakeLog, Long>, JpaSpecificationExecutor<IntakeLog> {

	/**
	 * 자정 배치 등 대량 선생성 시 스케줄별 N+1 존재 여부 조회를 제거하기 위한
	 * {@code (scheduleId, scheduledDate)} 복합 키 경량 프로젝션이다.
	 */
	record ScheduleDateKey(Long scheduleId, LocalDate scheduledDate) {
	}

	/**
	 * Smart Gate의 다음 미복용 판정 마감 시각 계산에 필요한 최소 스칼라 컬럼만 조회하는 경량 프로젝션이다.
	 * DB 방언별 날짜 연산 SQL 차이를 피해 PostgreSQL과 H2 양쪽에서 동일한 Java 시각 계산으로 이식성을 보장한다.
	 */
	record PendingMissedDeadlineProjection(OffsetDateTime scheduledDateTime, int missedThresholdMinutes) {
	}

	/**
	 * On-Demand 보정 생성 시 동일 스케줄·일자의 중복 삽입을 방지하기 위해 기존 기록 존재 여부를 확인한다.
	 */
	boolean existsByScheduleIdAndScheduledDate(Long scheduleId, LocalDate scheduledDate);

	/**
	 * 지정 날짜 집합에 이미 생성된 {@code (scheduleId, scheduledDate)} 복합 키를 일괄 조회해 배치 선생성 시 N+1을 제거한다.
	 */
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

	/**
	 * 스케줄 복용 시각 변경 동기화 등을 위해 스케줄 ID와 예정 일자로 단건 복약 기록을 조회한다.
	 */
	Optional<IntakeLog> findByScheduleIdAndScheduledDate(Long scheduleId, LocalDate scheduledDate);

	/**
	 * 프로필 삭제 시 해당 프로필에 소속된 모든 복약 기록을 일괄 삭제한다.
	 */
	void deleteByProfileId(Long profileId);

	/**
	 * 회원 탈퇴 시 대리 체크 주체 참조({@code checkedByUser})를 일괄 {@code NULL}로 해제한다.
	 * 벌크 {@code UPDATE} 전 미반영 변경을 플러시하고 실행 후 영속성 컨텍스트를 초기화
	 * ({@code flushAutomatically = true}, {@code clearAutomatically = true})해 1차 캐시와 DB 간 불일치를 방지한다.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE IntakeLog l
			SET l.checkedByUser = NULL
			WHERE l.checkedByUser.id = :userId
			""")
	int clearCheckedByUserId(@Param("userId") Long userId);

	/**
	 * 단건 복약 상태 변경·Snooze 시 {@code IntakeLog} 행에 {@code PESSIMISTIC_WRITE}({@code FOR UPDATE}) 잠금을 획득한다.
	 * PostgreSQL의 {@code LEFT OUTER JOIN FOR UPDATE} 제약과 연관 {@code Medication}의 1차 캐시 스테일 로딩
	 * (잔여 수량 Lost Update 원인)을 피하기 위해 조인 없이 단독 행만 잠근다.
	 */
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

	/**
	 * 다건 일괄 복약 상태 변경({@code batch-status}) 시 대상 {@code IntakeLog} 행들에 {@code PESSIMISTIC_WRITE} 잠금을 획득한다.
	 * {@code ORDER BY l.id ASC}로 모든 동시 트랜잭션의 잠금 순서를 고정해 AB-BA 데드락을 차단하며,
	 * 조인을 배제해 이어지는 2단계 {@code Medication} 잠금이 최신 DB 행을 읽어오도록 보장한다.
	 */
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

	/**
	 * 다건 {@code logId} 목록의 상세 정보({@code medication}, {@code schedule}, {@code checkedByUser})를
	 * {@code JOIN FETCH}로 일괄 조회한다(미체크·탈퇴 회원 허용을 위해 {@code checkedByUser}는 {@code LEFT JOIN FETCH}를 사용한다).
	 */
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

	/**
	 * 특정 프로필·일자의 복약 체크리스트를 연관 엔티티와 함께 단일 쿼리로 조회해 {@code open-in-view: false} 환경의 N+1을 방지한다.
	 */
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

	/**
	 * 프로필 소속을 검증하면서 단건 복약 기록과 연관 상세 정보를 {@code JOIN FETCH}로 조회한다.
	 */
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

	/**
	 * 지정 구간({@code fromTime}~{@code toTime})에 도래한 미발송 정시 복약 알림 대상
	 * ({@code PENDING}, {@code reminderSent = false}, 활성·알림 허용 스케줄)을 알림 발송에 필요한 연관 엔티티와 함께 조회한다.
	 */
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

	/**
	 * Smart Gate 캐시 계산을 위해 {@code fromTime} 이후 가장 빠른 미발송 정시 복약 알림 예정 시각({@code MIN})을 조회한다.
	 */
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

	/**
	 * Smart Gate 캐시 계산을 위해 미발송 Snooze 재알림 중 가장 빠른 {@code nextSnoozeAt}({@code MIN})을 조회한다.
	 */
	@Query("""
			SELECT MIN(l.nextSnoozeAt)
			FROM IntakeLog l
			WHERE l.status = com.yakieum.domain.intake.entity.IntakeStatus.SNOOZED
			  AND l.snoozeReminderSent = false
			  AND l.nextSnoozeAt IS NOT NULL
			""")
	OffsetDateTime findEarliestSnoozeReminderTime();

	/**
	 * Smart Gate의 다음 미복용 판정 마감 시각 산출을 위해 기준 시각 이전의 미완료 로그 예정 시각과
	 * 프로필별 유예 시간({@code missedThresholdMinutes})을 경량 프로젝션으로 조회한다.
	 */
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

	/**
	 * 기준 시각({@code now}) 이하로 도래한 미발송 Snooze 재알림 대상을 프로필·소유자·약물 정보와 함께 조회한다.
	 */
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

	/**
	 * 미복용({@code MISSED}) 자동 판정 배치에서 후보 대상({@code scheduledDateTime <= thresholdTime})을
	 * 프로필별 유예 시간 계산 및 보호자 알림 발송에 필요한 연관 엔티티와 함께 일괄 로딩한다.
	 */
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

	/**
	 * 월간 캘린더·약물별 순응도 통계 집계를 위해 기간 내 복약 기록과 {@code medication}을 {@code JOIN FETCH}로 일괄 조회한다.
	 */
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

	/**
	 * 스트릭·시간대 슬롯 인사이트 집계를 위해 기간 내 복약 기록과 {@code schedule}을 {@code JOIN FETCH}로 일괄 조회한다.
	 */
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

	/**
	 * 복약 이력 CSV/JSON 내보내기를 위해 기간 내 복약 기록과 {@code medication}, {@code schedule}, {@code checkedByUser}를
	 * 단일 쿼리로 일괄 조회한다.
	 */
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

	/**
	 * 가족 통합 대시보드 조회 시 다수 프로필의 지정 일자 복약 기록을 {@code profile}, {@code schedule}과 함께
	 * 단일 {@code IN} 쿼리로 일괄 로딩해 프로필 수만큼의 N+1 조회를 방지한다.
	 */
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
