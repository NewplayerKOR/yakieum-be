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
 * 프로필별 복용 약물(Medication) 엔티티의 데이터 접근을 담당하는 Repository이다.
 *
 * <p>동시 복약 체크 시 잔여 수량 경합을 차단하는 비관적 쓰기 잠금({@code PESSIMISTIC_WRITE}) 쿼리와,
 * {@code open-in-view: false} 환경에서 N+1 쿼리를 방지하는 {@code JOIN FETCH} 및 배치 집계 쿼리를 제공한다.
 */
public interface MedicationRepository extends JpaRepository<Medication, Long> {

	/**
	 * 프로필 요약 등에 노출할 활성 복용 약물 개수를 조회한다.
	 */
	long countByProfileIdAndActiveTrue(Long profileId);

	/**
	 * 프로필 삭제 시 해당 프로필에 소속된 모든 복용 약물을 일괄 삭제한다.
	 */
	void deleteByProfileId(Long profileId);

	/**
	 * 단건 복약 체크·취소 시 {@code SELECT ... FOR UPDATE}({@code PESSIMISTIC_WRITE})로 행 잠금을 획득한다.
	 * 동일 약물에 대한 동시 잔여 수량 차감·복원 요청 간 Lost Update를 방지한다.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT m
			FROM Medication m
			WHERE m.id = :medicationId
			""")
	Optional<Medication> findByIdForUpdate(@Param("medicationId") Long medicationId);

	/**
	 * 다건 일괄 복약 체크 시 대상 약물들에 {@code PESSIMISTIC_WRITE} 행 잠금을 일괄 획득한다.
	 * {@code ORDER BY m.id ASC}로 모든 트랜잭션의 잠금 획득 순서를 일관되게 고정해
	 * 동시 잔여 수량 갱신의 Lost Update와 교차 잠금(AB-BA) 데드락을 함께 방지한다.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT m
			FROM Medication m
			WHERE m.id IN :medicationIds
			ORDER BY m.id ASC
			""")
	List<Medication> findAllByIdInOrderByIdAscForUpdate(@Param("medicationIds") Collection<Long> medicationIds);

	/**
	 * 프로필의 전체 약물과 {@code DrugCache}를 단일 쿼리로 조회한다(수기 약물 포함을 위해 {@code LEFT JOIN FETCH}를 사용한다).
	 */
	@Query("""
			SELECT m
			FROM Medication m
			LEFT JOIN FETCH m.drugCache
			WHERE m.profile.id = :profileId
			ORDER BY m.createdAt DESC
			""")
	List<Medication> findAllWithDrugCacheByProfileId(@Param("profileId") Long profileId);

	/**
	 * 프로필의 활성·비활성 조건별 약물과 {@code DrugCache}를 {@code LEFT JOIN FETCH}로 일괄 조회한다.
	 */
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

	/**
	 * 프로필 소속을 검증하면서 단건 약물과 {@code DrugCache}를 {@code LEFT JOIN FETCH}로 조회한다.
	 */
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

	/**
	 * 프로필 내 활성 약물에 지정된 고유 그룹명 목록(공백·NULL 제외)을 오름차순으로 조회한다.
	 */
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

	/**
	 * 프로필 내 전체 약물에 지정된 고유 그룹명 목록(공백·NULL 제외)을 오름차순으로 조회한다.
	 */
	@Query("""
			SELECT DISTINCT m.groupName
			FROM Medication m
			WHERE m.profile.id = :profileId
			  AND m.groupName IS NOT NULL
			  AND TRIM(m.groupName) <> ''
			ORDER BY m.groupName ASC
			""")
	List<String> findDistinctGroupNamesByProfileId(@Param("profileId") Long profileId);

	/**
	 * 다수 프로필의 소진 임박 활성 약물({@code remainingQuantity <= dosageAmount * 3}) 개수를
	 * 단일 {@code GROUP BY} 쿼리로 집계해 프로필 목록 조회 시 N+1을 방지한다.
	 */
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

	/**
	 * 소진 임박 알림 배치용으로 재고 추적이 설정된 활성 정기 약물({@code prn = false})과
	 * 프로필·소유자 타임존 정보를 {@code JOIN FETCH}로 일괄 로딩한다.
	 */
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
