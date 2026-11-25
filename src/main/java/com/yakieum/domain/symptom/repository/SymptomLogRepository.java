package com.yakieum.domain.symptom.repository;

import com.yakieum.domain.symptom.entity.SymptomLog;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 복약 이상반응·증상 메모(SymptomLog) 데이터 접근 Repository.
 */
public interface SymptomLogRepository extends JpaRepository<SymptomLog, Long>, JpaSpecificationExecutor<SymptomLog> {

	@Override
	@EntityGraph(attributePaths = {"medication", "intakeLog", "recordedByUser"})
	Page<SymptomLog> findAll(Specification<SymptomLog> spec, Pageable pageable);

	@Query("""
			SELECT s
			FROM SymptomLog s
			LEFT JOIN FETCH s.medication m
			LEFT JOIN FETCH s.intakeLog l
			LEFT JOIN FETCH s.recordedByUser u
			WHERE s.id = :symptomLogId
			  AND s.profile.id = :profileId
			""")
	Optional<SymptomLog> findWithDetailsByIdAndProfileId(
			@Param("symptomLogId") Long symptomLogId,
			@Param("profileId") Long profileId
	);

	@Query("""
			SELECT s
			FROM SymptomLog s
			LEFT JOIN FETCH s.medication m
			WHERE s.profile.id = :profileId
			  AND s.occurredAt >= :startInclusive
			  AND s.occurredAt < :endExclusive
			ORDER BY s.occurredAt DESC, s.id DESC
			""")
	List<SymptomLog> findRecentWithMedicationByProfileIdAndOccurredAtRange(
			@Param("profileId") Long profileId,
			@Param("startInclusive") OffsetDateTime startInclusive,
			@Param("endExclusive") OffsetDateTime endExclusive,
			Pageable pageable
	);

	void deleteByProfileId(Long profileId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE SymptomLog s
			SET s.recordedByUser = NULL
			WHERE s.recordedByUser.id = :userId
			""")
	int clearRecordedByUserId(@Param("userId") Long userId);
}
