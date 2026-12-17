package com.yakieum.domain.medication.repository;

import com.yakieum.domain.medication.entity.MedicationRefillLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 약물 리필 감사 이력(MedicationRefillLog) 엔티티의 데이터 접근을 담당하는 Repository이다.
 */
public interface MedicationRefillLogRepository extends JpaRepository<MedicationRefillLog, Long> {

	/**
	 * 특정 약물의 리필 이력을 최신순({@code refilledAt DESC, id DESC})으로 조회한다.
	 * 탈퇴 회원이 기록한 이력({@code recordedByUser == null})을 누락하지 않으면서 N+1을 방지하기 위해
	 * {@code LEFT JOIN FETCH}를 사용한다.
	 */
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

	/**
	 * 프로필 삭제 시 소속 약물의 리필 이력을 일괄 정리한다.
	 */
	void deleteByProfileId(Long profileId);

	/**
	 * 회원 탈퇴 시 공유 프로필의 리필 감사 이력을 보존하면서 FK 제약을 해소하기 위해
	 * {@code recordedByUser} 참조만 {@code NULL}로 해제한다.
	 * 벌크 UPDATE와 영속성 컨텍스트 간 불일치를 방지하기 위해 즉시 flush 및 clear를 수행한다.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE MedicationRefillLog r
			SET r.recordedByUser = NULL
			WHERE r.recordedByUser.id = :userId
			""")
	int clearRecordedByUserId(@Param("userId") Long userId);
}
