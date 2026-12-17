package com.yakieum.domain.user.dto;

import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import java.time.OffsetDateTime;

/**
 * 내 계정 정보 조회({@code GET /api/v1/users/me})와 부분 수정({@code PATCH /api/v1/users/me})
 * 성공 응답 본문을 담는다 (API_SPEC.md 4.6절).
 */
public record UserMeResponse(
		Long userId,
		String email,
		String name,
		AuthProvider authProvider,
		boolean pushEnabled,
		// IANA 타임존 식별자 문자열이다(기본값 Asia/Seoul).
		String timezone,
		OffsetDateTime createdAt
) {

	/**
	 * {@link User} 엔티티의 현재 계정 상태를 응답 DTO로 변환한다.
	 *
	 * @param user 변환할 회원 엔티티
	 * @return 회원 계정 조회·수정 응답 DTO
	 */
	public static UserMeResponse from(User user) {
		return new UserMeResponse(
				user.getId(),
				user.getEmail(),
				user.getName(),
				user.getAuthProvider(),
				user.isPushEnabled(),
				user.getTimezone(),
				user.getCreatedAt()
		);
	}
}
