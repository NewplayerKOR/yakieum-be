package com.phillog.domain.medication.repository;

import com.phillog.domain.medication.entity.MedicationRefillLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 약물 리필 이력(MedicationRefillLog) 데이터 접근 Repository.
 */
public interface MedicationRefillLogRepository extends JpaRepository<MedicationRefillLog, Long> {

	@Query("""
			SELECT r
			FROM MedicationRefillLog r
			LEFT JOIN FETCH r.recordedByUser u
			WHERE r.medication.id = :medicationId
			  AND r.profile.id = :profileId
			ORDER BY r.refilledAt DESC, r.id DESC
			""")
	List<MedicationRefillLog> findAllWithRecordedByUserByMedicationIdAndProfileId(
			@Param("medicationId") Long medicationId,
			@Param("profileId") Long profileId
	);

	void deleteByProfileId(Long profileId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE MedicationRefillLog r
			SET r.recordedByUser = NULL
			WHERE r.recordedByUser.id = :userId
			""")
	int clearRecordedByUserId(@Param("userId") Long userId);
}
