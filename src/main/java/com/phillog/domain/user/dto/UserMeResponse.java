package com.phillog.domain.user.dto;

import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import java.time.OffsetDateTime;

/**
 * 내 계정 정보 조회 및 수정 응답 DTO (API_SPEC.md 4.6절).
 */
public record UserMeResponse(
		Long userId,
		String email,
		String name,
		AuthProvider authProvider,
		boolean pushEnabled,
		String timezone,
		OffsetDateTime createdAt
) {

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
