package com.phillog.domain.user.service;

import com.phillog.domain.user.dto.UserMeResponse;
import com.phillog.domain.user.dto.UserUpdateRequest;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 내 계정 정보 조회 및 수정 비즈니스 로직을 처리하는 서비스.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

	private final UserRepository userRepository;

	/**
	 * 현재 인증된 회원의 계정 정보를 조회한다.
	 */
	public UserMeResponse getMe(Long userId) {
		User user = findUserById(userId);
		return UserMeResponse.from(user);
	}

	/**
	 * 현재 인증된 회원의 이름, 푸시 알림 설정, 타임존을 부분 수정한다.
	 */
	@Transactional
	public UserMeResponse updateMe(Long userId, UserUpdateRequest request) {
		User user = findUserById(userId);
		user.updateInfo(request.name(), request.pushEnabled(), request.timezone());
		return UserMeResponse.from(user);
	}

	private User findUserById(Long userId) {
		return userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
	}
}
