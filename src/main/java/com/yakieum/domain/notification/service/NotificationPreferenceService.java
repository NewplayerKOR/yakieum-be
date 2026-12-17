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
 * 사용자별 알림 세부 수신 설정(전체 Push, 유형별 토글)과 방해 금지 시간 조회·수정을 담당하는 서비스이다
 * (SRS.md 5.11절 F8, API_SPEC.md 10.5~10.6절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationPreferenceService {

	private final UserRepository userRepository;

	/**
	 * 현재 인증 사용자의 알림 세부 수신 설정 및 방해 금지 시간을 조회한다.
	 *
	 * @param userId 조회할 인증 사용자 ID
	 * @return 현재 저장된 알림 수신 설정 응답
	 * @throws BusinessException 사용자가 존재하지 않으면 {@link ErrorCode#USER_NOT_FOUND}를 발생시킨다.
	 */
	public NotificationPreferencesResponse getPreferences(Long userId) {
		User user = findUserById(userId);
		return NotificationPreferencesResponse.from(user);
	}

	/**
	 * 현재 인증 사용자의 알림 세부 수신 설정 및 방해 금지 시간을 부분 수정한다.
	 *
	 * <p>요청 DTO에서 {@code null}이 아닌 필드만 엔티티에 반영해 기존 설정을 보존하며,
	 * 방해 금지 시간 유효성 검증은 {@link User#updateNotificationPreferences} 도메인 메서드에 위임한다.
	 *
	 * @param userId 수정할 인증 사용자 ID
	 * @param request 부분 수정 요청({@code null}이면 변경 없이 현재 설정을 반환한다)
	 * @return 갱신된 알림 수신 설정 응답
	 * @throws BusinessException 사용자가 존재하지 않으면 {@link ErrorCode#USER_NOT_FOUND}를 발생시킨다.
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
