package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.dto.NotificationPreferencesResponse;
import com.yakieum.domain.notification.dto.NotificationPreferencesUpdateRequest;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사용자 알림 세부 수신 설정 및 방해 금지 시간 조회·수정 서비스 (SRS.md 5.11절 F8, API_SPEC.md 10.5~10.6절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationPreferenceService {

	private final UserRepository userRepository;

	/**
	 * 현재 인증 사용자의 알림 세부 수신 설정 및 방해 금지 시간을 조회한다.
	 */
	public NotificationPreferencesResponse getPreferences(Long userId) {
		User user = findUserById(userId);
		return NotificationPreferencesResponse.from(user);
	}

	/**
	 * 현재 인증 사용자의 알림 세부 수신 설정 및 방해 금지 시간을 부분 수정한다.
	 */
	@Transactional
	public NotificationPreferencesResponse updatePreferences(
			Long userId,
			NotificationPreferencesUpdateRequest request
	) {
		User user = findUserById(userId);
		if (request != null) {
			user.updateNotificationPreferences(
					request.pushEnabled(),
					request.quietHoursEnabled(),
					request.quietStartTime(),
					request.quietEndTime(),
					request.receiveIntakeReminder(),
					request.receiveMissedAlert(),
					request.receiveCaregiverTakenAlert(),
					request.receiveLowStockAlert()
			);
		}
		return NotificationPreferencesResponse.from(user);
	}

	private User findUserById(Long userId) {
		return userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
	}
}
