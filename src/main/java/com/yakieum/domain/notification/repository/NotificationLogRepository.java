package com.yakieum.domain.notification.repository;

import com.yakieum.domain.notification.entity.NotificationLog;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 인앱 알림 이력함({@link NotificationLog}) 엔티티의 JPA 데이터 접근과 벌크 상태 갱신·정리를 담당한다 (SRS.md 5.11절 F6).
 */
public interface NotificationLogRepository extends JpaRepository<NotificationLog, Long> {

	/**
	 * 수신 회원의 전체 인앱 알림 이력을 최신순({@code createdAt DESC, id DESC})으로 페이지네이션 조회한다.
	 * 동일 타임스탬프 구간에서도 안정적인 페이지 경계를 보장하기 위해 {@code id DESC} 보조 정렬을 적용한다.
	 */
	Page<NotificationLog> findByRecipientUserIdOrderByCreatedAtDescIdDesc(Long recipientUserId, Pageable pageable);

	/**
	 * 수신 회원의 미읽음 인앱 알림 이력만 최신순({@code createdAt DESC, id DESC})으로 페이지네이션 조회한다.
	 */
	Page<NotificationLog> findByRecipientUserIdAndReadFalseOrderByCreatedAtDescIdDesc(
			Long recipientUserId,
			Pageable pageable
	);

	/**
	 * 수신 회원의 전체 미읽음 알림 건수를 집계한다(인앱 알림 배지 및 목록 응답의 {@code unreadCount} 산출용).
	 */
	long countByRecipientUserIdAndReadFalse(Long recipientUserId);

	/**
	 * 알림 식별자와 수신 회원 식별자를 함께 조건으로 조회해 타인 소유 알림의 읽음 처리를 차단한다.
	 */
	Optional<NotificationLog> findByIdAndRecipientUserId(Long id, Long recipientUserId);

	/**
	 * 수신 회원의 모든 미읽음 인앱 알림을 단일 벌크 {@code UPDATE}로 읽음 처리한다.
	 * JPQL 벌크 수정은 JPA Auditing을 거치지 않으므로 {@code updatedAt}을 명시적으로 갱신하며,
	 * 영속성 컨텍스트의 구버전 엔티티 불일치를 막기 위해 {@code flushAutomatically}와 {@code clearAutomatically}를 활성화한다.
	 *
	 * @param recipientUserId 대상 수신 회원 ID
	 * @param readAt          일괄 기록할 읽음 시각 및 수정 시각
	 * @return 미읽음에서 읽음으로 갱신된 알림 건수
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE NotificationLog nl
			SET nl.read = true, nl.readAt = :readAt, nl.updatedAt = :readAt
			WHERE nl.recipientUser.id = :recipientUserId
			  AND nl.read = false
			""")
	int markAllAsReadByRecipientUserId(
			@Param("recipientUserId") Long recipientUserId,
			@Param("readAt") OffsetDateTime readAt
	);

	/**
	 * 30일 보관 주기 기준 시각({@code cutoff}) 이전의 만료 알림 이력을 일괄 물리 삭제한다.
	 *
	 * @param cutoff 삭제 기준 경계 시각(이 시각 미만 생성 이력을 삭제한다)
	 * @return 삭제된 만료 알림 이력 건수
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("DELETE FROM NotificationLog nl WHERE nl.createdAt < :cutoff")
	int deleteByCreatedAtBefore(@Param("cutoff") OffsetDateTime cutoff);

	/**
	 * 회원 탈퇴 시 해당 회원이 수신한 모든 인앱 알림 이력을 일괄 물리 삭제한다.
	 *
	 * @param recipientUserId 탈퇴 대상 회원 ID
	 * @return 삭제된 알림 이력 건수
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("DELETE FROM NotificationLog nl WHERE nl.recipientUser.id = :recipientUserId")
	int deleteByRecipientUserId(@Param("recipientUserId") Long recipientUserId);
}
