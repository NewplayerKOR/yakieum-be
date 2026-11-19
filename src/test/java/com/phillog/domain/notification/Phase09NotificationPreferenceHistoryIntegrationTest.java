package com.phillog.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.entity.NotificationLog;
import com.phillog.domain.notification.entity.NotificationType;
import com.phillog.domain.notification.entity.PushSubscription;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.notification.service.IntakeNotificationBatchService;
import com.phillog.domain.notification.service.NotificationHistoryService;
import com.phillog.domain.notification.service.WebPushSender;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.RefreshTokenRepository;
import com.phillog.domain.user.repository.UserRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Phase 09 알림 세부 수신 설정·방해 금지 시간(F8) 및 인앱 알림 이력함(F6) 통합 테스트.
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase09NotificationPreferenceHistoryIntegrationTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private ProfileRepository profileRepository;

	@Autowired
	private ProfileShareRepository profileShareRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private IntakeNotificationBatchService intakeNotificationBatchService;

	@Autowired
	private NotificationHistoryService notificationHistoryService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private WebPushSender webPushSender;

	private MockMvc mockMvc;
	private final Map<Long, String> tokenStore = new ConcurrentHashMap<>();

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();

		tokenStore.clear();
		notificationLogRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();

		doAnswer(invocation -> {
			tokenStore.put(invocation.getArgument(0), invocation.getArgument(1));
			return null;
		}).when(refreshTokenRepository).save(anyLong(), anyString(), any());
		when(refreshTokenRepository.findByUserId(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(tokenStore.get(invocation.getArgument(0))));
		doAnswer(invocation -> {
			tokenStore.remove(invocation.getArgument(0));
			return null;
		}).when(refreshTokenRepository).deleteByUserId(anyLong());

		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any()))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));
	}

	@Test
	@DisplayName("알림 세부 설정 조회·수정, 자정 경계 방해 금지 Web Push 억제 + 인앱 이력 적재, 유형 토글 차단을 통합 검증한다")
	void preferencesQuietHoursAndTypeToggleFlow() throws Exception {
		AuthSession owner = signup("p09-owner@phillog.com", "Password123!", "홍길동");
		Long profileId = profileRepository.findByOwnerUserIdOrderByIdAsc(owner.userId()).getFirst().getId();

		// 1. 기본 설정 조회
		mockMvc.perform(get("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.pushEnabled").value(true))
				.andExpect(jsonPath("$.data.quietHoursEnabled").value(false))
				.andExpect(jsonPath("$.data.receiveIntakeReminder").value(true))
				.andExpect(jsonPath("$.data.receiveMissedAlert").value(true))
				.andExpect(jsonPath("$.data.receiveCaregiverTakenAlert").value(true))
				.andExpect(jsonPath("$.data.receiveLowStockAlert").value(true));

		// 2. 방해 금지 활성화 시 시작/종료 동일 시각 오류 -> 400 COMMON_INVALID_INPUT
		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "quietHoursEnabled": true,
								  "quietStartTime": "22:00",
								  "quietEndTime": "22:00"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 3. 자정 경계 방해 금지(22:00~07:00) 설정
		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "quietHoursEnabled": true,
								  "quietStartTime": "22:00",
								  "quietEndTime": "07:00"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.quietHoursEnabled").value(true))
				.andExpect(jsonPath("$.data.quietStartTime").value("22:00:00"))
				.andExpect(jsonPath("$.data.quietEndTime").value("07:00:00"));

		// 4. Web Push 구독 등록 및 23:30 KST 복약 기록 생성
		registerSubscription(owner.accessToken(), "https://fcm.googleapis.com/fcm/send/p09-quiet");
		Profile profile = profileRepository.findById(profileId).orElseThrow();
		Medication med = medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("야간약")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build());
		IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(med)
				.plannedTime(LocalTime.of(23, 30))
				.daysOfWeekMask("1111111")
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build());

		OffsetDateTime quietTime = ZonedDateTime.of(LocalDate.of(2026, 11, 19), LocalTime.of(23, 30), KST)
				.toOffsetDateTime();
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.of(2026, 11, 19))
				.scheduledDateTime(quietTime)
				.status(IntakeStatus.PENDING)
				.build());

		// 5. 23:30 KST 알림 실행 -> Web Push 억제, 인앱 NotificationLog 정상 적재
		intakeNotificationBatchService.processDueReminders(quietTime);
		verify(webPushSender, never()).send(any(), any());

		mockMvc.perform(get("/api/v1/notifications")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.unreadCount").value(1))
				.andExpect(jsonPath("$.data.notifications.content[0].notificationType").value("INTAKE_REMINDER"))
				.andExpect(jsonPath("$.data.notifications.content[0].profileId").value(profileId))
				.andExpect(jsonPath("$.data.notifications.content[0].read").value(false));

		// 6. receiveIntakeReminder = false 전환 후 08:00 KST 비방해금지 시간대 알림 -> Web Push·인앱 모두 미발송
		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "receiveIntakeReminder": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.receiveIntakeReminder").value(false));

		OffsetDateTime morningTime = ZonedDateTime.of(LocalDate.of(2026, 11, 20), LocalTime.of(8, 0), KST)
				.toOffsetDateTime();
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.of(2026, 11, 20))
				.scheduledDateTime(morningTime)
				.status(IntakeStatus.PENDING)
				.build());

		intakeNotificationBatchService.processDueReminders(morningTime);
		verify(webPushSender, never()).send(any(), any());
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.userId())).isEqualTo(1L);

		// 7. receiveIntakeReminder = true 재활성화 후 09:00 KST 비방해금지 알림 -> Web Push 발송 + 인앱 2건
		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "receiveIntakeReminder": true
								}
								"""))
				.andExpect(status().isOk());

		OffsetDateTime nineAm = ZonedDateTime.of(LocalDate.of(2026, 11, 21), LocalTime.of(9, 0), KST)
				.toOffsetDateTime();
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.of(2026, 11, 21))
				.scheduledDateTime(nineAm)
				.status(IntakeStatus.PENDING)
				.build());

		intakeNotificationBatchService.processDueReminders(nineAm);
		verify(webPushSender, timeout(3000)).send(any(PushSubscription.class), any());
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.userId())).isEqualTo(2L);
	}

	@Test
	@DisplayName("인앱 알림 읽음(단건 멱등·타인 404·전체 일괄), 30일 경과 정리 및 회원탈퇴 연쇄 삭제를 통합 검증한다")
	void historyReadCleanupAndWithdrawCascade() throws Exception {
		AuthSession owner = signup("p09-inbox@phillog.com", "Password123!", "수신자");
		AuthSession other = signup("p09-other@phillog.com", "Password123!", "타인");
		User ownerEntity = userRepository.findById(owner.userId()).orElseThrow();

		NotificationLog log1 = notificationLogRepository.save(NotificationLog.builder()
				.recipientUser(ownerEntity)
				.profileId(100L)
				.notificationType(NotificationType.INTAKE_REMINDER)
				.title("복약 알림 1")
				.body("내용 1")
				.url("/profiles/100/intake-logs")
				.payloadJson("{\"type\":\"INTAKE_REMINDER\",\"profileId\":100}")
				.read(false)
				.build());
		NotificationLog log2 = notificationLogRepository.save(NotificationLog.builder()
				.recipientUser(ownerEntity)
				.profileId(100L)
				.notificationType(NotificationType.CAREGIVER_TAKEN_ALERT)
				.title("복약 완료 알림 2")
				.body("내용 2")
				.url("/profiles/100/intake-logs")
				.payloadJson("{\"type\":\"CAREGIVER_TAKEN_ALERT\",\"profileId\":100}")
				.read(false)
				.build());
		NotificationLog oldLog = notificationLogRepository.save(NotificationLog.builder()
				.recipientUser(ownerEntity)
				.profileId(100L)
				.notificationType(NotificationType.CAREGIVER_MISSED_ALERT)
				.title("31일 전 알림")
				.body("오래된 알림")
				.url("/profiles/100/intake-logs")
				.read(false)
				.build());

		// 타인이 owner 알림 읽음 시도 -> 404 NOTIFICATION_NOT_FOUND
		mockMvc.perform(patch("/api/v1/notifications/{id}/read", log1.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + other.accessToken()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));

		// 본인 단건 읽음 + 재호출 멱등(readAt 유지)
		MvcResult firstRead = mockMvc.perform(patch("/api/v1/notifications/{id}/read", log1.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.read").value(true))
				.andReturn();
		String firstReadAt = JsonPath.read(
				firstRead.getResponse().getContentAsString(StandardCharsets.UTF_8),
				"$.data.readAt"
		);

		MvcResult secondRead = mockMvc.perform(patch("/api/v1/notifications/{id}/read", log1.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.read").value(true))
				.andReturn();
		String secondReadAt = JsonPath.read(
				secondRead.getResponse().getContentAsString(StandardCharsets.UTF_8),
				"$.data.readAt"
		);
		assertThat(OffsetDateTime.parse(secondReadAt).toInstant().truncatedTo(ChronoUnit.MICROS))
				.isEqualTo(OffsetDateTime.parse(firstReadAt).toInstant().truncatedTo(ChronoUnit.MICROS));

		// unreadOnly=true 조회 -> 2건(log2, oldLog)
		mockMvc.perform(get("/api/v1/notifications")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.param("unreadOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.unreadCount").value(2))
				.andExpect(jsonPath("$.data.notifications.totalElements").value(2));

		// 전체 일괄 읽음 -> updatedCount == 2, unreadCount == 0
		mockMvc.perform(patch("/api/v1/notifications/read-all")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.updatedCount").value(2));
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.userId())).isZero();

		// 31일 경과 알림 정리 스케줄러 로직 검증
		OffsetDateTime now = OffsetDateTime.now(KST);
		jdbcTemplate.update(
				"UPDATE notification_logs SET created_at = ? WHERE id = ?",
				now.minusDays(31),
				oldLog.getId()
		);
		int deleted = notificationHistoryService.cleanupExpiredNotifications(now);
		assertThat(deleted).isEqualTo(1);
		assertThat(notificationLogRepository.findById(oldLog.getId())).isEmpty();
		assertThat(notificationLogRepository.findById(log1.getId())).isPresent();
		assertThat(notificationLogRepository.findById(log2.getId())).isPresent();

		// 회원탈퇴 시 남은 notification_logs FK 충돌 없이 물리 삭제 검증
		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\": \"Password123!\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		assertThat(userRepository.findById(owner.userId())).isEmpty();
		assertThat(notificationLogRepository.findAll()).isEmpty();
	}

	private AuthSession signup(String email, String password, String name) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content(String.format("""
								{
								  "email": "%s",
								  "password": "%s",
								  "name": "%s"
								}
								""", email, password, name)))
				.andExpect(status().isCreated())
				.andReturn();

		String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		Long userId = ((Number) JsonPath.read(body, "$.data.userId")).longValue();
		String accessToken = JsonPath.read(body, "$.data.accessToken");
		return new AuthSession(userId, accessToken);
	}

	private void registerSubscription(String accessToken, String endpoint) throws Exception {
		mockMvc.perform(post("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(String.format("""
								{
								  "endpoint": "%s",
								  "p256dh": "BIPUL12DLfytvTajnryr2PRd",
								  "auth": "FPssNDTKnInHVnd",
								  "userAgent": "JUnit-Phase09"
								}
								""", endpoint)))
				.andExpect(status().isCreated());
	}

	private record AuthSession(Long userId, String accessToken) {
	}
}
