package com.yakieum.domain.notification.dto;

import java.time.LocalTime;

/**
 * 알림 세부 수신 설정 및 방해 금지 시간 부분 수정({@code PATCH /api/v1/notifications/preferences})
 * 요청 본문을 담는다 (API_SPEC.md 10.6절).
 *
 * <p>모든 필드는 선택 입력이며 {@code null}로 생략된 항목은 기존 설정을 유지한다.
 * 단, 기존 설정과 병합한 최종 상태에서 {@code quietHoursEnabled}가 {@code true}이면
 * {@code quietStartTime}과 {@code quietEndTime}이 모두 존재하고 서로 달라야 한다.
 */
public record NotificationPreferencesUpdateRequest(
		Boolean pushEnabled,
		Boolean quietHoursEnabled,
		LocalTime quietStartTime,
		LocalTime quietEndTime,
		Boolean receiveIntakeReminder,
		Boolean receiveMissedAlert,
		Boolean receiveCaregiverTakenAlert,
		Boolean receiveLowStockAlert
) {
}
