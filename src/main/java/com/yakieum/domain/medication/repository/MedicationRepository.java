package com.yakieum.domain.medication.repository;

import com.yakieum.domain.medication.entity.Medication;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 프로필별 복용 약물(Medication) 데이터 접근 Repository.
 */
public interface MedicationRepository extends JpaRepository<Medication, Long> {

	long countByProfileIdAndActiveTrue(Long profileId);

	void deleteByProfileId(Long profileId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT m
			FROM Medication m
			WHERE m.id = :medicationId
			""")
	Optional<Medication> findByIdForUpdate(@Param("medicationId") Long medicationId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT m
			FROM Medication m
			WHERE m.id IN :medicationIds
			ORDER BY m.id ASC
			""")
	List<Medication> findAllByIdInOrderByIdAscForUpdate(@Param("medicationIds") Collection<Long> medicationIds);

	@Query("""
			SELECT m
			FROM Medication m
			LEFT JOIN FETCH m.drugCache
			WHERE m.profile.id = :profileId
			ORDER BY m.createdAt DESC
			""")
	List<Medication> findAllWithDrugCacheByProfileId(@Param("profileId") Long profileId);

	@Query("""
			SELECT m
			FROM Medication m
			LEFT JOIN FETCH m.drugCache
			WHERE m.profile.id = :profileId
			  AND m.active = :active
			ORDER BY m.createdAt DESC
			""")
	List<Medication> findAllWithDrugCacheByProfileIdAndActive(
			@Param("profileId") Long profileId,
			@Param("active") boolean active
	);

	@Query("""
			SELECT m
			FROM Medication m
			LEFT JOIN FETCH m.drugCache
			WHERE m.id = :medicationId
			  AND m.profile.id = :profileId
			""")
	Optional<Medication> findWithDrugCacheByIdAndProfileId(
			@Param("medicationId") Long medicationId,
			@Param("profileId") Long profileId
	);

	@Query("""
			SELECT DISTINCT m.groupName
			FROM Medication m
			WHERE m.profile.id = :profileId
			  AND m.active = true
			  AND m.groupName IS NOT NULL
			  AND TRIM(m.groupName) <> ''
			ORDER BY m.groupName ASC
			""")
	List<String> findDistinctGroupNamesByProfileIdAndActiveTrue(@Param("profileId") Long profileId);

	@Query("""
			SELECT DISTINCT m.groupName
			FROM Medication m
			WHERE m.profile.id = :profileId
			  AND m.groupName IS NOT NULL
			  AND TRIM(m.groupName) <> ''
			ORDER BY m.groupName ASC
			""")
	List<String> findDistinctGroupNamesByProfileId(@Param("profileId") Long profileId);

	@Query("""
			SELECT m.profile.id, COUNT(m)
			FROM Medication m
			WHERE m.profile.id IN :profileIds
			  AND m.active = true
			  AND m.remainingQuantity IS NOT NULL
			  AND m.dosageAmount IS NOT NULL
			  AND m.remainingQuantity <= (m.dosageAmount * 3)
			GROUP BY m.profile.id
			""")
	List<Object[]> countLowStockActiveMedicationsByProfileIds(@Param("profileIds") Collection<Long> profileIds);

	@Query("""
			SELECT m
			FROM Medication m
			JOIN FETCH m.profile p
			JOIN FETCH p.ownerUser u
			WHERE m.active = true
			  AND m.prn = false
			  AND m.remainingQuantity IS NOT NULL
			ORDER BY p.id ASC, m.id ASC
			""")
	List<Medication> findAllActiveRegularWithProfileAndOwnerAndRemainingQuantity();
}
