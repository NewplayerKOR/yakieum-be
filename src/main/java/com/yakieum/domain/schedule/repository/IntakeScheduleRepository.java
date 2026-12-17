package com.yakieum.domain.schedule.repository;

import com.yakieum.domain.schedule.entity.IntakeSchedule;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 하이브리드 복약 스케줄(IntakeSchedule) 엔티티의 데이터 접근을 담당하는 Repository이다.
 *
 * <p>{@code open-in-view: false} 환경에서 응답 DTO 변환이나 배치 스케줄러 실행 시 지연 로딩 예외와
 * N+1 쿼리를 차단하기 위해, 연관 엔티티({@code medication}, {@code profile}, {@code ownerUser})가 필요한
 * 조회에는 {@code JOIN FETCH} 커스텀 쿼리를 제공한다.
 */
public interface IntakeScheduleRepository extends JpaRepository<IntakeSchedule, Long> {

	/**
	 * 프로필의 활성 복약 스케줄을 예정 시각 오름차순으로 조회한다(연관 엔티티 로딩이 불필요한 경량 조회에 사용한다).
	 */
	List<IntakeSchedule> findByProfileIdAndActiveTrueOrderByPlannedTimeAsc(Long profileId);

	/**
	 * 특정 약물에 연결된 전체 복약 스케줄 목록(비활성 포함)을 조회한다.
	 */
	List<IntakeSchedule> findByMedicationId(Long medicationId);

	/**
	 * 특정 약물에 연결된 활성 복약 스케줄 목록을 조회한다.
	 */
	List<IntakeSchedule> findByMedicationIdAndActiveTrue(Long medicationId);

	/**
	 * 여러 약물 ID에 속한 활성 스케줄을 {@code IN} 절 단일 쿼리로 일괄 조회하여 약물별 N+1 조회를 방지한다.
	 */
	List<IntakeSchedule> findByMedicationIdInAndActiveTrue(Collection<Long> medicationIds);

	/**
	 * 프로필 삭제 시 해당 프로필에 종속된 복약 스케줄을 일괄 삭제한다(외래 키 무결성을 위해 {@code IntakeLog} 삭제 이후 호출한다).
	 */
	void deleteByProfileId(Long profileId);

	/**
	 * 프로필의 전체 스케줄을 약물({@code medication})과 {@code JOIN FETCH}로 함께 로딩하여 목록 응답 변환 시 N+1 쿼리를 방지한다.
	 */
	@Query("""
			SELECT s
			FROM IntakeSchedule s
			JOIN FETCH s.medication m
			WHERE s.profile.id = :profileId
			ORDER BY s.plannedTime ASC, s.id ASC
			""")
	List<IntakeSchedule> findAllWithMedicationByProfileId(@Param("profileId") Long profileId);

	/**
	 * 프로필의 활성 또는 비활성 스케줄을 약물({@code medication})과 {@code JOIN FETCH}로 함께 로딩하여 N+1 쿼리를 방지한다.
	 */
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

	/**
	 * 단건 스케줄 수정·비활성화 시 프로필 소속 범위 검증과 약물({@code medication}) {@code JOIN FETCH}를 단일 쿼리로 수행한다.
	 */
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

	/**
	 * 스케줄과 약물이 모두 활성인 전체 대상을 {@code profile}, {@code ownerUser}, {@code medication}과
	 * 단일 {@code JOIN FETCH}로 일괄 로딩한다.
	 *
	 * <p>배치·일일 복약 로그 생성 및 알림 스케줄러가 소유 회원 타임존({@code ownerUser.timezone})과
	 * 약물 정보를 참조할 때 발생하는 N+1 쿼리와 지연 로딩 예외를 차단한다.
	 */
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

	/**
	 * 지정한 프로필 ID 집합에 속한 활성 스케줄·활성 약물을 {@code profile}, {@code ownerUser}, {@code medication}과
	 * {@code JOIN FETCH}로 일괄 로딩하여 다중 프로필 배치 처리 시 N+1 쿼리를 방지한다.
	 */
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
