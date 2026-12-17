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
 * 복약 이상반응·증상 메모({@link SymptomLog}) 데이터 접근 Repository이다.
 */
public interface SymptomLogRepository extends JpaRepository<SymptomLog, Long>, JpaSpecificationExecutor<SymptomLog> {

	/**
	 * 동적 필터 조건으로 증상 메모를 페이징 조회하며, 연관 엔티티({@code medication}, {@code intakeLog}, {@code recordedByUser})를
	 * {@link EntityGraph}로 함께 로딩해 DTO 변환 시 N+1 쿼리를 방지한다.
	 */
	@Override
	@EntityGraph(attributePaths = {"medication", "intakeLog", "recordedByUser"})
	Page<SymptomLog> findAll(Specification<SymptomLog> spec, Pageable pageable);

	/**
	 * 지정 프로필 소속의 단건 증상 메모를 연관 약물·복약 기록·작성자와 함께 {@code LEFT JOIN FETCH}로 조회한다.
	 */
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

	/**
	 * 의료진 제출용 요약 리포트 집계를 위해 반열린 기간({@code [startInclusive, endExclusive)}) 내 증상 메모를
	 * 최신순({@code occurredAt DESC, id DESC})으로 지정 건수만큼 조회한다.
	 */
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

	/**
	 * 프로필 삭제 시 해당 프로필에 속한 모든 증상 메모를 일괄 삭제한다.
	 */
	void deleteByProfileId(Long profileId);

	/**
	 * 회원 탈퇴 시 해당 회원이 작성한 증상 메모의 작성자 참조({@code recordedByUser})만 {@code NULL}로 해제한다.
	 * 벌크 UPDATE 직후 영속성 컨텍스트 불일치를 방지하기 위해 {@code flushAutomatically}와 {@code clearAutomatically}를 활성화한다.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE SymptomLog s
			SET s.recordedByUser = NULL
			WHERE s.recordedByUser.id = :userId
			""")
	int clearRecordedByUserId(@Param("userId") Long userId);
}
