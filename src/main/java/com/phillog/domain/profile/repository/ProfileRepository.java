package com.phillog.domain.profile.repository;

import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.RelationshipType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 복용 대상자 프로필(Profile) 데이터 접근 Repository.
 */
public interface ProfileRepository extends JpaRepository<Profile, Long> {

	List<Profile> findByOwnerUserIdOrderByIdAsc(Long ownerUserId);

	Optional<Profile> findFirstByOwnerUserIdAndRelationshipOrderByIdAsc(
			Long ownerUserId,
			RelationshipType relationship
	);
}
