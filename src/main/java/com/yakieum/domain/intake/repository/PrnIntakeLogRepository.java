package com.yakieum.domain.intake.repository;

import com.yakieum.domain.intake.entity.PrnIntakeLog;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 필요시 복용(PRN) 기록({@link PrnIntakeLog})의 데이터 접근을 담당하는 Repository이다.
 *
 * <p>PRN 안전 가드(최소 복용 간격·1일 최대 복용 횟수) 평가 쿼리, {@code open-in-view: false} 환경에서
 * N+1을 방지하는 {@code JOIN FETCH} 조회, 회원 탈퇴·프로필 삭제 정리 쿼리를 제공한다.
 */
public interface PrnIntakeLogRepository extends JpaRepository<PrnIntakeLog, Long> {

	/**
	 * 최소 복용 간격 안전 가드 평가를 위해 기준 시각({@code takenAt}) 이전 가장 최근 PRN 복용 1건을 조회한다.
	 */
	Optional<PrnIntakeLog> findTopByMedicationIdAndTakenAtLessThanEqualOrderByTakenAtDescIdDesc(
			Long medicationId,
			OffsetDateTime takenAt
	);

	/**
	 * 1일 최대 복용 횟수 안전 가드 평가를 위해 반개구간 {@code [startInclusive, endExclusive)} 내 누적 복용 횟수를 집계한다.
	 */
	long countByMedicationIdAndTakenAtGreaterThanEqualAndTakenAtLessThan(
			Long medicationId,
			OffsetDateTime startInclusive,
			OffsetDateTime endExclusive
	);

	/**
	 * 프로필의 지정 반개구간 {@code [startInclusive, endExclusive)} PRN 복용 이력을
	 * {@code medication}·{@code checkedByUser}({@code LEFT JOIN FETCH})와 함께 최신순으로 일괄 조회한다.
	 */
	@Query("""
			SELECT p
			FROM PrnIntakeLog p
			JOIN FETCH p.medication m
			LEFT JOIN FETCH p.checkedByUser u
			WHERE p.profile.id = :profileId
			  AND p.takenAt >= :startInclusive
			  AND p.takenAt < :endExclusive
			ORDER BY p.takenAt DESC, p.id DESC
			""")
	List<PrnIntakeLog> findAllWithDetailsByProfileIdAndTakenAtRange(
			@Param("profileId") Long profileId,
			@Param("startInclusive") OffsetDateTime startInclusive,
			@Param("endExclusive") OffsetDateTime endExclusive
	);

	/**
	 * 프로필 소속을 검증하면서 PRN 기록 삭제 및 잔여 수량 복원에 필요한 단건 기록과 연관 엔티티를 {@code JOIN FETCH}로 조회한다.
	 */
	@Query("""
			SELECT p
			FROM PrnIntakeLog p
			JOIN FETCH p.medication m
			LEFT JOIN FETCH p.checkedByUser u
			WHERE p.id = :prnLogId
			  AND p.profile.id = :profileId
			""")
	Optional<PrnIntakeLog> findWithDetailsByIdAndProfileId(
			@Param("prnLogId") Long prnLogId,
			@Param("profileId") Long profileId
	);

	/**
	 * 프로필 삭제 시 해당 프로필에 소속된 모든 PRN 복용 기록을 일괄 삭제한다.
	 */
	void deleteByProfileId(Long profileId);

	/**
	 * 회원 탈퇴 시 대리 기록 주체 참조({@code checkedByUser})를 일괄 {@code NULL}로 해제한다.
	 * {@code flushAutomatically = true}, {@code clearAutomatically = true}로 벌크 {@code UPDATE} 전후
	 * 영속성 컨텍스트와 DB 간 정합성을 유지한다.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE PrnIntakeLog p
			SET p.checkedByUser = NULL
			WHERE p.checkedByUser.id = :userId
			""")
	int clearCheckedByUserId(@Param("userId") Long userId);
}
