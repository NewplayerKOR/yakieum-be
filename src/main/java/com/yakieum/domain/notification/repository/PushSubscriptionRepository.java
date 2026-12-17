package com.yakieum.domain.notification.repository;

import com.yakieum.domain.notification.entity.PushSubscription;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * PWA Web Push 단말 구독({@link PushSubscription}) 엔티티의 JPA 조회, 배치 페치 및 만료 구독 벌크 비활성화를 담당한다.
 */
public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {

	/**
	 * 전역 유니크 키인 {@code endpoint}로 기존 구독을 조회한다(재구독 시 기존 레코드 갱신 및 소유권 이전 판단용).
	 */
	Optional<PushSubscription> findByEndpoint(String endpoint);

	/**
	 * 회원 ID와 {@code endpoint} 조합으로 본인 소유의 구독만 조회한다(구독 해제 시 타인 구독 변경 방지용).
	 */
	Optional<PushSubscription> findByUserIdAndEndpoint(Long userId, String endpoint);

	/**
	 * 단일 회원의 활성 구독 단말 목록을 조회한다(테스트 푸시 진단 발송용).
	 */
	List<PushSubscription> findByUserIdAndActiveTrue(Long userId);

	/**
	 * 회원 탈퇴 시 해당 회원의 모든 Web Push 구독 레코드를 물리 삭제한다.
	 */
	void deleteByUserId(Long userId);

	/**
	 * 발송 대상 회원 ID 집합에 대해 활성 상태({@code active = true})이면서 전체 푸시 수신이 허용된
	 * ({@code pushEnabled = true}) 구독 목록을 {@code JOIN FETCH}로 일괄 조회한다.
	 * 다수 수신자 배치 발송 시 회원별 N+1 쿼리를 방지하기 위한 조회 쿼리이다.
	 *
	 * @param userIds 알림 발송 대상 회원 ID 집합
	 * @return 발송 가능한 활성 {@link PushSubscription} 목록
	 */
	@Query("""
			SELECT ps
			FROM PushSubscription ps
			JOIN FETCH ps.user u
			WHERE u.id IN :userIds
			  AND ps.active = true
			  AND u.pushEnabled = true
			""")
	List<PushSubscription> findActiveEnabledByUserIds(@Param("userIds") Collection<Long> userIds);

	/**
	 * Push 서비스가 만료·해지(HTTP 404/410)를 응답한 구독 ID 집합을 단일 벌크 {@code UPDATE}로 일괄 비활성화한다.
	 * JPQL 벌크 수정은 JPA Auditing을 거치지 않으므로 {@code updatedAt}을 명시적으로 갱신하며,
	 * 영속성 컨텍스트 일관성을 유지하기 위해 {@code flushAutomatically}와 {@code clearAutomatically}를 활성화한다.
	 *
	 * @param ids       비활성화할 만료 구독 ID 집합
	 * @param updatedAt 기록할 수정 시각
	 * @return 활성 상태에서 비활성화로 전환된 구독 건수
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE PushSubscription ps
			SET ps.active = false,
			    ps.updatedAt = :updatedAt
			WHERE ps.id IN :ids
			  AND ps.active = true
			""")
	int deactivateByIdIn(
			@Param("ids") Collection<Long> ids,
			@Param("updatedAt") OffsetDateTime updatedAt
	);
}
