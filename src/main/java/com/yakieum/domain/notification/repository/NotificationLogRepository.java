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
 * 인앱 알림 이력함 저장소 (SRS.md 5.11절 F6).
 */
public interface NotificationLogRepository extends JpaRepository<NotificationLog, Long> {

	Page<NotificationLog> findByRecipientUserIdOrderByCreatedAtDescIdDesc(Long recipientUserId, Pageable pageable);

	Page<NotificationLog> findByRecipientUserIdAndReadFalseOrderByCreatedAtDescIdDesc(
			Long recipientUserId,
			Pageable pageable
	);

	long countByRecipientUserIdAndReadFalse(Long recipientUserId);

	Optional<NotificationLog> findByIdAndRecipientUserId(Long id, Long recipientUserId);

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

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("DELETE FROM NotificationLog nl WHERE nl.createdAt < :cutoff")
	int deleteByCreatedAtBefore(@Param("cutoff") OffsetDateTime cutoff);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("DELETE FROM NotificationLog nl WHERE nl.recipientUser.id = :recipientUserId")
	int deleteByRecipientUserId(@Param("recipientUserId") Long recipientUserId);
}
