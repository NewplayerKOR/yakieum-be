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
 * 프로필 공유(ProfileShare) 엔티티의 초대 검증, 권한 조회 및 배치 알림 대상 조회를 담당하는 Repository이다.
 *
 * <p>단방향 LAZY 연관 관계에서 N+1 쿼리와 지연 로딩 예외를 방지하기 위해
 * 용도별로 {@code JOIN FETCH} 및 {@code LEFT JOIN FETCH} 커스텀 쿼리를 제공한다.
 */
public interface ProfileShareRepository extends JpaRepository<ProfileShare, Long> {

	Optional<ProfileShare> findByInviteCode(String inviteCode);

	boolean existsByInviteCode(String inviteCode);

	/**
	 * 초대 코드 수락 시 대상 프로필과 소유자 정보를 단일 쿼리로 함께 로딩해 자기 초대 검증과 응답 생성을 처리한다.
	 */
	@Query("""
			SELECT ps
			FROM ProfileShare ps
			JOIN FETCH ps.profile p
			JOIN FETCH p.ownerUser
			WHERE ps.inviteCode = :inviteCode
			""")
	Optional<ProfileShare> findWithProfileAndOwnerByInviteCode(@Param("inviteCode") String inviteCode);

	/**
	 * 공유 설정 수정·해제 시 프로필, 소유자, 공유 대상 회원을 함께 조회한다.
	 * 미수락(PENDING) 상태에서는 {@code sharedUser}가 null이므로 {@code LEFT JOIN FETCH}로 행 누락을 방지한다.
	 */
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

	/**
	 * 초대 수락 시 기존 공유 이력(ACCEPTED 중복 차단 또는 과거 REVOKED 정리)을 상태와 무관하게 조회한다.
	 */
	Optional<ProfileShare> findByProfileIdAndSharedUserId(Long profileId, Long sharedUserId);

	/**
	 * 권한 검증 시 요청 회원이 특정 상태(주로 ACCEPTED)의 공유 권한을 보유하는지 단건 조회한다.
	 */
	Optional<ProfileShare> findByProfileIdAndSharedUserIdAndStatus(
			Long profileId,
			Long sharedUserId,
			ShareStatus status
	);

	/**
	 * 소유 프로필 요약 응답의 공유 활성 여부({@code isShared})를 판별한다.
	 */
	boolean existsByProfileIdAndStatus(Long profileId, ShareStatus status);

	/**
	 * 프로필 삭제 시 해당 프로필에 연결된 모든 공유 레코드를 일괄 삭제한다.
	 */
	void deleteByProfileId(Long profileId);

	/**
	 * 회원탈퇴 시 탈퇴 회원이 공유 보호자로 참여 중인 공유 레코드를 일괄 삭제한다.
	 */
	void deleteBySharedUserId(Long sharedUserId);

	/**
	 * 회원이 공유 수락한 타인 프로필 목록 조회 시 프로필과 소유자를 2단 JOIN FETCH로 함께 로딩해 N+1을 방지한다.
	 */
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

	/**
	 * 특정 프로필의 공유 보호자 목록을 최신 생성순으로 조회한다.
	 * 미수락(PENDING) 초대의 {@code sharedUser}가 null이어도 포함되도록 {@code LEFT JOIN FETCH}를 사용한다.
	 */
	@Query("""
			SELECT ps
			FROM ProfileShare ps
			LEFT JOIN FETCH ps.sharedUser
			WHERE ps.profile.id = :profileId
			ORDER BY ps.createdAt DESC
			""")
	List<ProfileShare> findAllWithSharedUserByProfileId(@Param("profileId") Long profileId);

	/**
	 * 단건 복약·미복용·PRN 보호자 알림 발송 시 ACCEPTED 상태이면서 미복용 알림 수신이 활성화된 보호자만 조회한다.
	 */
	@Query("""
			SELECT ps
			FROM ProfileShare ps
			JOIN FETCH ps.sharedUser u
			WHERE ps.profile.id = :profileId
			  AND ps.status = com.yakieum.domain.profile.entity.ShareStatus.ACCEPTED
			  AND ps.receiveMissedAlert = true
			""")
	List<ProfileShare> findAcceptedAlertTargetsByProfileId(@Param("profileId") Long profileId);

	/**
	 * 다수 프로필을 처리하는 알림 배치(예: 약물 소진 임박 알림)에서 수락된 보호자를 IN 절로 일괄 조회해 N+1을 방지한다.
	 */
	@Query("""
			SELECT ps
			FROM ProfileShare ps
			JOIN FETCH ps.sharedUser u
			WHERE ps.profile.id IN :profileIds
			  AND ps.status = com.yakieum.domain.profile.entity.ShareStatus.ACCEPTED
			""")
	List<ProfileShare> findAcceptedSharesWithUserByProfileIdIn(@Param("profileIds") Collection<Long> profileIds);
}
