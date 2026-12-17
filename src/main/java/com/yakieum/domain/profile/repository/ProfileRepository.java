package com.yakieum.domain.profile.repository;

import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.RelationshipType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 복용 대상자 프로필(Profile) 엔티티의 데이터 접근을 담당하는 Repository이다.
 *
 * <p>{@code open-in-view: false} 환경에서 {@code ownerUser} 접근 시 지연 로딩 예외와 N+1 쿼리를 방지하기 위해
 * 소유자 정보가 필요한 조회에는 {@code JOIN FETCH} 커스텀 쿼리를 제공한다.
 */
public interface ProfileRepository extends JpaRepository<Profile, Long> {

	/**
	 * 회원탈퇴 등 소유자 엔티티 재조회가 필요 없는 내부 정리 작업에서 소유 프로필 목록을 ID 오름차순으로 조회한다.
	 */
	List<Profile> findByOwnerUserIdOrderByIdAsc(Long ownerUserId);

	/**
	 * 접근 가능한 프로필 목록 조회 시 소유자({@code ownerUser})를 JOIN FETCH로 함께 로딩해 N+1 쿼리를 방지한다.
	 */
	@Query("""
			SELECT p
			FROM Profile p
			JOIN FETCH p.ownerUser
			WHERE p.ownerUser.id = :ownerUserId
			ORDER BY p.id ASC
			""")
	List<Profile> findAllWithOwnerByOwnerUserIdOrderByIdAsc(@Param("ownerUserId") Long ownerUserId);

	/**
	 * 권한 검증({@code ProfileAccessValidator}) 진입점에서 프로필과 소유자 정보를 단일 쿼리로 조회한다.
	 */
	@Query("""
			SELECT p
			FROM Profile p
			JOIN FETCH p.ownerUser
			WHERE p.id = :profileId
			""")
	Optional<Profile> findWithOwnerById(@Param("profileId") Long profileId);

	/**
	 * 로그인·토큰 발급 등 인증 흐름에서 회원의 대표 본인(SELF) 프로필을 조회한다.
	 */
	Optional<Profile> findFirstByOwnerUserIdAndRelationshipOrderByIdAsc(
			Long ownerUserId,
			RelationshipType relationship
	);
}
