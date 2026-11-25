package com.yakieum.domain.schedule.repository;

import com.yakieum.domain.schedule.entity.IntakeSchedule;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 하이브리드 복약 스케줄(IntakeSchedule) 데이터 접근 Repository.
 */
public interface IntakeScheduleRepository extends JpaRepository<IntakeSchedule, Long> {

	List<IntakeSchedule> findByProfileIdAndActiveTrueOrderByPlannedTimeAsc(Long profileId);

	List<IntakeSchedule> findByMedicationId(Long medicationId);

	List<IntakeSchedule> findByMedicationIdAndActiveTrue(Long medicationId);

	List<IntakeSchedule> findByMedicationIdInAndActiveTrue(Collection<Long> medicationIds);

	void deleteByProfileId(Long profileId);

	@Query("""
			SELECT s
			FROM IntakeSchedule s
			JOIN FETCH s.medication m
			WHERE s.profile.id = :profileId
			ORDER BY s.plannedTime ASC, s.id ASC
			""")
	List<IntakeSchedule> findAllWithMedicationByProfileId(@Param("profileId") Long profileId);

	@Query("""
			SELECT s
			FROM IntakeSchedule s
			JOIN FETCH s.medication m
			WHERE s.profile.id = :profileId
			  AND s.active = :active
			ORDER BY s.plannedTime ASC, s.id ASC
			""")
	List<IntakeSchedule> findAllWithMedicationByProfileIdAndActive(
			@Param("profileId") Long profileId,
			@Param("active") boolean active
	);

	@Query("""
			SELECT s
			FROM IntakeSchedule s
			JOIN FETCH s.medication m
			WHERE s.id = :scheduleId
			  AND s.profile.id = :profileId
			""")
	Optional<IntakeSchedule> findWithMedicationByIdAndProfileId(
			@Param("scheduleId") Long scheduleId,
			@Param("profileId") Long profileId
	);

	@Query("""
			SELECT s
			FROM IntakeSchedule s
			JOIN FETCH s.profile p
			JOIN FETCH p.ownerUser u
			JOIN FETCH s.medication m
			WHERE s.active = true
			  AND m.active = true
			ORDER BY p.id ASC, s.plannedTime ASC, s.id ASC
			""")
	List<IntakeSchedule> findAllActiveWithProfileAndMedication();

	@Query("""
			SELECT s
			FROM IntakeSchedule s
			JOIN FETCH s.profile p
			JOIN FETCH p.ownerUser u
			JOIN FETCH s.medication m
			WHERE s.profile.id IN :profileIds
			  AND s.active = true
			  AND m.active = true
			ORDER BY p.id ASC, s.plannedTime ASC, s.id ASC
			""")
	List<IntakeSchedule> findAllActiveWithProfileAndMedicationByProfileIdIn(
			@Param("profileIds") Collection<Long> profileIds
	);
}
