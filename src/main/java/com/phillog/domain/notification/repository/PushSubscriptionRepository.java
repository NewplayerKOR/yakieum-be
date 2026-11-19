package com.phillog.domain.notification.repository;

import com.phillog.domain.notification.entity.PushSubscription;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Web Push 구독 정보 저장소.
 */
public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {

	Optional<PushSubscription> findByEndpoint(String endpoint);

	Optional<PushSubscription> findByUserIdAndEndpoint(Long userId, String endpoint);

	List<PushSubscription> findByUserIdAndActiveTrue(Long userId);

	void deleteByUserId(Long userId);

	@Query("""
			SELECT ps
			FROM PushSubscription ps
			JOIN FETCH ps.user u
			WHERE u.id IN :userIds
			  AND ps.active = true
			  AND u.pushEnabled = true
			""")
	List<PushSubscription> findActiveEnabledByUserIds(@Param("userIds") Collection<Long> userIds);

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
