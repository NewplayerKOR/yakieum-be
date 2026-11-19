package com.phillog.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.notification.dto.NotificationHistoryResponse;
import com.phillog.domain.notification.dto.NotificationPreferencesResponse;
import com.phillog.domain.notification.dto.NotificationPreferencesUpdateRequest;
import com.phillog.domain.notification.dto.NotificationReadAllResponse;
import com.phillog.domain.notification.dto.NotificationReadResponse;
import com.phillog.domain.notification.entity.NotificationLog;
import com.phillog.domain.notification.entity.NotificationType;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * NotificationPreferenceService 및 NotificationHistoryService 단위 테스트.
 */
class NotificationPreferenceAndHistoryServiceTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	private UserRepository userRepository;
	private NotificationLogRepository notificationLogRepository;
	private NotificationPreferenceService preferenceService;
	private NotificationHistoryService historyService;
	private Clock fixedClock;

	@BeforeEach
	void setUp() {
		userRepository = mock(UserRepository.class);
		notificationLogRepository = mock(NotificationLogRepository.class);
		fixedClock = Clock.fixed(Instant.parse("2026-11-19T03:00:00Z"), KST); // 2026-11-19T12:00:00+09:00
		preferenceService = new NotificationPreferenceService(userRepository);
		historyService = new NotificationHistoryService(
				notificationLogRepository,
				JsonMapper.builder().build(),
				fixedClock
		);
	}

	@Test
	@DisplayName("알림 세부 설정 수정 시 전달된 필드만 부분 수정하고 방해 금지 시간 유효성을 검증한다")
	void updatePreferencesPartialPatchAndValidation() {
		User user = User.builder()
				.email("user@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);
		when(userRepository.findById(1L)).thenReturn(Optional.of(user));

		// quietHoursEnabled=true인데 시각 누락 -> 400 COMMON_INVALID_INPUT
		assertThatThrownBy(() -> preferenceService.updatePreferences(
				1L,
				new NotificationPreferencesUpdateRequest(null, true, LocalTime.of(22, 0), null, null, null, null, null)
		))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);

		// quietHoursEnabled=true이고 시작/종료 시각 동일 -> 400 COMMON_INVALID_INPUT
		assertThatThrownBy(() -> preferenceService.updatePreferences(
				1L,
				new NotificationPreferencesUpdateRequest(
						null, true, LocalTime.of(22, 0), LocalTime.of(22, 0), null, null, null, null
				)
		))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);

		// 정상 설정
		NotificationPreferencesResponse updated = preferenceService.updatePreferences(
				1L,
				new NotificationPreferencesUpdateRequest(
						true, true, LocalTime.of(22, 0), LocalTime.of(7, 0), true, true, false, true
				)
		);
		assertThat(updated.quietHoursEnabled()).isTrue();
		assertThat(updated.quietStartTime()).isEqualTo(LocalTime.of(22, 0));
		assertThat(updated.quietEndTime()).isEqualTo(LocalTime.of(7, 0));
		assertThat(updated.receiveCaregiverTakenAlert()).isFalse();
		assertThat(updated.receiveIntakeReminder()).isTrue();
	}

	@Test
	@DisplayName("인앱 알림 이력 조회 시 size 상한(50)을 보정하고 unreadCount와 payload 맵을 반환한다")
	void getNotificationsClampsSizeAndDeserializesPayload() {
		User user = User.builder().email("user@phillog.com").name("홍길동").authProvider(AuthProvider.LOCAL).build();
		NotificationLog log = NotificationLog.builder()
				.recipientUser(user)
				.profileId(12L)
				.notificationType(NotificationType.CAREGIVER_TAKEN_ALERT)
				.title("복약 완료 알림")
				.body("어머니님의 [비염약 · 코싹정] 복약을 완료했습니다.")
				.url("/profiles/12/intake-logs")
				.payloadJson("{\"type\":\"CAREGIVER_TAKEN_ALERT\",\"profileId\":12,\"count\":1}")
				.read(false)
				.build();
		ReflectionTestUtils.setField(log, "id", 9001L);

		when(notificationLogRepository.findByRecipientUserIdAndReadFalseOrderByCreatedAtDescIdDesc(
				eq(1L), eq(PageRequest.of(0, 50))
		)).thenReturn(new PageImpl<>(List.of(log), PageRequest.of(0, 50), 1));
		when(notificationLogRepository.countByRecipientUserIdAndReadFalse(1L)).thenReturn(3L);

		NotificationHistoryResponse response = historyService.getNotifications(1L, true, -1, 100);

		assertThat(response.unreadCount()).isEqualTo(3L);
		assertThat(response.notifications().size()).isEqualTo(50);
		assertThat(response.notifications().content()).hasSize(1);
		assertThat(response.notifications().content().getFirst().payload())
				.containsEntry("type", "CAREGIVER_TAKEN_ALERT")
				.containsEntry("profileId", 12)
				.containsEntry("count", 1);
	}

	@Test
	@DisplayName("단건 읽음 처리는 기 읽음 상태의 readAt을 보존하며(멱등), 타인/미존재 시 NOTIFICATION_NOT_FOUND를 던진다")
	void markAsReadIsIdempotentAndRejectsUnknownOrOtherUsersNotification() {
		User user = User.builder().email("user@phillog.com").name("홍길동").authProvider(AuthProvider.LOCAL).build();
		OffsetDateTime originalReadAt = OffsetDateTime.parse("2026-11-19T09:00:00+09:00");
		NotificationLog alreadyReadLog = NotificationLog.builder()
				.recipientUser(user)
				.notificationType(NotificationType.INTAKE_REMINDER)
				.title("복약 시간 알림")
				.body("내용")
				.read(true)
				.readAt(originalReadAt)
				.build();
		ReflectionTestUtils.setField(alreadyReadLog, "id", 10L);

		when(notificationLogRepository.findByIdAndRecipientUserId(10L, 1L)).thenReturn(Optional.of(alreadyReadLog));
		when(notificationLogRepository.findByIdAndRecipientUserId(99L, 1L)).thenReturn(Optional.empty());

		NotificationReadResponse idempotent = historyService.markAsRead(1L, 10L);
		assertThat(idempotent.read()).isTrue();
		assertThat(idempotent.readAt()).isEqualTo(originalReadAt);

		assertThatThrownBy(() -> historyService.markAsRead(1L, 99L))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.NOTIFICATION_NOT_FOUND);
	}

	@Test
	@DisplayName("전체 읽음 처리와 30일 경과 정리 스케줄러 로직이 올바른 기준 시각으로 Repository를 호출한다")
	void markAllAsReadAndCleanupExpiredNotifications() {
		OffsetDateTime fixedNow = OffsetDateTime.now(fixedClock);
		when(notificationLogRepository.markAllAsReadByRecipientUserId(eq(1L), eq(fixedNow))).thenReturn(4);
		when(notificationLogRepository.deleteByCreatedAtBefore(eq(fixedNow.minusDays(30)))).thenReturn(7);

		NotificationReadAllResponse readAll = historyService.markAllAsRead(1L);
		int deleted = historyService.cleanupExpiredNotifications(fixedNow);

		assertThat(readAll.updatedCount()).isEqualTo(4);
		assertThat(deleted).isEqualTo(7);
		verify(notificationLogRepository).deleteByCreatedAtBefore(fixedNow.minusDays(30));
	}
}
