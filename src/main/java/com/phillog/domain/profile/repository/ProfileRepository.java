package com.phillog.domain.profile.repository;

import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.RelationshipType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 복용 대상자 프로필(Profile) 데이터 접근 Repository.
 */
public interface ProfileRepository extends JpaRepository<Profile, Long> {

	List<Profile> findByOwnerUserIdOrderByIdAsc(Long ownerUserId);

	@Query("""
			SELECT p
			FROM Profile p
			JOIN FETCH p.ownerUser
			WHERE p.ownerUser.id = :ownerUserId
			ORDER BY p.id ASC
			""")
	List<Profile> findAllWithOwnerByOwnerUserIdOrderByIdAsc(@Param("ownerUserId") Long ownerUserId);

	@Query("""
			SELECT p
			FROM Profile p
			JOIN FETCH p.ownerUser
			WHERE p.id = :profileId
			""")
	Optional<Profile> findWithOwnerById(@Param("profileId") Long profileId);

	Optional<Profile> findFirstByOwnerUserIdAndRelationshipOrderByIdAsc(
			Long ownerUserId,
			RelationshipType relationship
	);
}
