package com.yakieum.domain.profile.repository;

import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.ShareStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 프로필 공유(ProfileShare) 데이터 접근 Repository.
 */
public interface ProfileShareRepository extends JpaRepository<ProfileShare, Long> {

	Optional<ProfileShare> findByInviteCode(String inviteCode);

	boolean existsByInviteCode(String inviteCode);

	@Query("""
			SELECT ps
			FROM ProfileShare ps
			JOIN FETCH ps.profile p
			JOIN FETCH p.ownerUser
			WHERE ps.inviteCode = :inviteCode
			""")
	Optional<ProfileShare> findWithProfileAndOwnerByInviteCode(@Param("inviteCode") String inviteCode);

	@Query("""
			SELECT ps
			FROM ProfileShare ps
			JOIN FETCH ps.profile p
			JOIN FETCH p.ownerUser
			LEFT JOIN FETCH ps.sharedUser
			WHERE ps.id = :shareId
			  AND ps.profile.id = :profileId
			""")
	Optional<ProfileShare> findWithDetailsByIdAndProfileId(
			@Param("shareId") Long shareId,
			@Param("profileId") Long profileId
	);

	Optional<ProfileShare> findByProfileIdAndSharedUserId(Long profileId, Long sharedUserId);

	Optional<ProfileShare> findByProfileIdAndSharedUserIdAndStatus(
			Long profileId,
			Long sharedUserId,
			ShareStatus status
	);

	boolean existsByProfileIdAndStatus(Long profileId, ShareStatus status);

	void deleteByProfileId(Long profileId);

	void deleteBySharedUserId(Long sharedUserId);

	@Query("""
			SELECT ps
			FROM ProfileShare ps
			JOIN FETCH ps.profile p
			JOIN FETCH p.ownerUser
			WHERE ps.sharedUser.id = :sharedUserId
			  AND ps.status = :status
			ORDER BY ps.id ASC
			""")
	List<ProfileShare> findAllWithProfileBySharedUserIdAndStatus(
			@Param("sharedUserId") Long sharedUserId,
			@Param("status") ShareStatus status
	);

	@Query("""
			SELECT ps
			FROM ProfileShare ps
			LEFT JOIN FETCH ps.sharedUser
			WHERE ps.profile.id = :profileId
			ORDER BY ps.createdAt DESC
			""")
	List<ProfileShare> findAllWithSharedUserByProfileId(@Param("profileId") Long profileId);

	@Query("""
			SELECT ps
			FROM ProfileShare ps
			JOIN FETCH ps.sharedUser u
			WHERE ps.profile.id = :profileId
			  AND ps.status = com.yakieum.domain.profile.entity.ShareStatus.ACCEPTED
			  AND ps.receiveMissedAlert = true
			""")
	List<ProfileShare> findAcceptedAlertTargetsByProfileId(@Param("profileId") Long profileId);

	@Query("""
			SELECT ps
			FROM ProfileShare ps
			JOIN FETCH ps.sharedUser u
			WHERE ps.profile.id IN :profileIds
			  AND ps.status = com.yakieum.domain.profile.entity.ShareStatus.ACCEPTED
			""")
	List<ProfileShare> findAcceptedSharesWithUserByProfileIdIn(@Param("profileIds") Collection<Long> profileIds);
}
