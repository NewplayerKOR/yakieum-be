package com.phillog.domain.intake.repository;

import com.phillog.domain.intake.entity.PrnIntakeLog;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 필요시 복용(PRN) 기록(PrnIntakeLog) 데이터 접근 Repository.
 */
public interface PrnIntakeLogRepository extends JpaRepository<PrnIntakeLog, Long> {

	Optional<PrnIntakeLog> findTopByMedicationIdAndTakenAtLessThanEqualOrderByTakenAtDescIdDesc(
			Long medicationId,
			OffsetDateTime takenAt
	);

	long countByMedicationIdAndTakenAtGreaterThanEqualAndTakenAtLessThan(
			Long medicationId,
			OffsetDateTime startInclusive,
			OffsetDateTime endExclusive
	);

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

	void deleteByProfileId(Long profileId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE PrnIntakeLog p
			SET p.checkedByUser = NULL
			WHERE p.checkedByUser.id = :userId
			""")
	int clearCheckedByUserId(@Param("userId") Long userId);
}
