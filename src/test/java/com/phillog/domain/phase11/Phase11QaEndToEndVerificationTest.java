package com.phillog.domain.phase11;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.entity.PrnIntakeLog;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.intake.repository.PrnIntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRefillLogRepository;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.profile.entity.Gender;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileShare;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.entity.ShareRole;
import com.phillog.domain.profile.entity.ShareStatus;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.symptom.entity.SymptomLog;
import com.phillog.domain.symptom.entity.SymptomSeverity;
import com.phillog.domain.symptom.repository.SymptomLogRepository;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.security.JwtTokenProvider;
import com.phillog.global.security.TokenRevocationService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TASK-P11-QA-01 독립 QA E2E 교차 검증 테스트:
 * 1) F4 진료 요약 리포트: days=0/1/365 경계, 비활성 약물 제외, 이상반응 50건 상한 절삭, 무경고 consultationNotice null, PENDING 공유자 403
 * 2) F10 스트릭/취약 시간대 인사이트: America/New_York 타임존 기본 30일, 오늘 100% 달성 포함 스트릭, 동률 시 missedCount 우선, OTHER 슬롯, 366일 400
 * 3) F12 CSV/JSON 백업 내보내기: bom=false/true 바이트 검증, CSV Injection 6종 + RFC 4180 복합 이스케이프, 366일 통과/367일 400, 대문자 JSON, null 작성자 무결성
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase11QaEndToEndVerificationTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	private static final ZoneId NY = ZoneId.of("America/New_York");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private ProfileRepository profileRepository;

	@Autowired
	private ProfileShareRepository profileShareRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private MedicationRefillLogRepository medicationRefillLogRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private PrnIntakeLogRepository prnIntakeLogRepository;

	@Autowired
	private SymptomLogRepository symptomLogRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@MockitoBean
	private TokenRevocationService tokenRevocationService;

	@BeforeEach
	void setUp() {
		lenient().when(tokenRevocationService.isAccessTokenRevoked(anyLong(), anyLong())).thenReturn(false);
		lenient().when(tokenRevocationService.isAccessTokenRevoked(any(), anyLong())).thenReturn(false);

		symptomLogRepository.deleteAll();
		prnIntakeLogRepository.deleteAll();
		medicationRefillLogRepository.deleteAll();
		intakeLogRepository.deleteAll();
		intakeScheduleRepository.deleteAll();
		medicationRepository.deleteAll();
		notificationLogRepository.deleteAll();
		pushSubscriptionRepository.deleteAll();
		profileShareRepository.deleteAll();
		profileRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	@DisplayName("QA-E2E-1: 진료 요약 리포트 days=0/1/365 경계, 비활성 약물 제외, 이상반응 50건 상한 절삭, 무경고 면책 고지 및 PENDING 공유자 403")
	void medicalSummaryBoundarySymptomCapAndPendingShareRbac() throws Exception {
		User owner = saveUser("qa-p11-f4-owner@phillog.com", "리포트소유자", "Asia/Seoul");
		User pendingUser = saveUser("qa-p11-f4-pending@phillog.com", "미수락자", "Asia/Seoul");
		Profile profile = saveProfile(owner, "본인", LocalDate.of(1990, 5, 15));

		profileShareRepository.save(ProfileShare.builder()
				.profile(profile)
				.sharedUser(pendingUser)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.PENDING)
				.inviteCode("qa-pending-p11")
				.build());

		// 활성 약물 1개 + 비활성 약물 1개(제외 대상)
		Medication activeMed = medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("비타민D")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.CAPSULE)
				.remainingQuantity(new BigDecimal("15.00"))
				.active(true)
				.build());
		medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("중단된약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.active(false)
				.build());

		intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(activeMed)
				.scheduleType(ScheduleType.INTERVAL_HOURS)
				.intervalHours(24)
				.plannedTime(LocalTime.of(9, 0))
				.startDate(LocalDate.now(KST).minusDays(10))
				.active(true)
				.build());

		// 당일 내 이상반응 55건 적재(자정 직후 실행 시에도 days=1 구간에 포함되도록 당일 12:00 기준 역산) -> 응답은 최신순 최대 50건으로 절삭되어야 함
		OffsetDateTime baseOccurred = LocalDate.now(KST).atTime(12, 0).atZone(KST).toOffsetDateTime();
		for (int i = 0; i < 55; i++) {
			symptomLogRepository.save(SymptomLog.builder()
					.profile(profile)
					.medication(activeMed)
					.recordedByUser(owner)
					.occurredAt(baseOccurred.minusMinutes(i))
					.severity(SymptomSeverity.MILD)
					.symptoms(List.of("증상" + i))
					.memo("메모" + i)
					.build());
		}

		String ownerToken = bearerToken(owner);
		String pendingToken = bearerToken(pendingUser);

		// 1) days=0 -> 400 COMMON_INVALID_INPUT
		mockMvc.perform(get("/api/v1/profiles/{profileId}/reports/medical-summary", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.param("days", "0"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 2) days=1 (최소 경계) -> 200 OK, 비활성 약물 제외, 무경고 시에도 참고용 면책 고지 포함, 이상반응 최대 50건(최신 0번 우선)
		mockMvc.perform(get("/api/v1/profiles/{profileId}/reports/medical-summary", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.param("days", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.days").value(1))
				.andExpect(jsonPath("$.data.activeMedications.length()").value(1))
				.andExpect(jsonPath("$.data.activeMedications[0].displayName").value("비타민D"))
				.andExpect(jsonPath("$.data.activeMedications[0].daysRemaining").value(15))
				.andExpect(jsonPath("$.data.durWarnings.length()").value(0))
				.andExpect(jsonPath("$.data.consultationNotice").isNotEmpty())
				.andExpect(jsonPath("$.data.recentSymptoms.length()").value(50))
				.andExpect(jsonPath("$.data.recentSymptoms[0].memo").value("메모0"));

		// 3) days=365 (최대 경계) -> 200 OK
		mockMvc.perform(get("/api/v1/profiles/{profileId}/reports/medical-summary", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.param("days", "365"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.days").value(365));

		// 4) PENDING 공유자 접근 차단 -> 403 PROFILE_ACCESS_DENIED
		mockMvc.perform(get("/api/v1/profiles/{profileId}/reports/medical-summary", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, pendingToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));
	}

	@Test
	@DisplayName("QA-E2E-2: 인사이트 America/New_York 기본 30일, 오늘 100% 완료 포함 스트릭, 동률 시 missedCount 우선 및 OTHER 슬롯·경계 검증")
	void insightsTimezoneTodayAchievedTieBreakerAndBoundaries() throws Exception {
		User nyOwner = saveUser("qa-p11-f10-ny@phillog.com", "뉴욕사용자", "America/New_York");
		Profile nyProfile = saveProfile(nyOwner, "뉴욕본인", LocalDate.of(1985, 8, 20));
		Profile emptyProfile = saveProfile(nyOwner, "빈프로필", LocalDate.of(1992, 1, 1));
		String nyToken = bearerToken(nyOwner);

		LocalDate nyToday = LocalDate.now(NY);

		// 1) 이력 없는 빈 프로필 + 파라미터 생략 -> NY 기준 최근 30일, 스트릭 0, weakestTimeSlot null
		mockMvc.perform(get("/api/v1/profiles/{profileId}/statistics/insights", emptyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, nyToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.startDate").value(nyToday.minusDays(29).toString()))
				.andExpect(jsonPath("$.data.endDate").value(nyToday.toString()))
				.andExpect(jsonPath("$.data.currentStreakDays").value(0))
				.andExpect(jsonPath("$.data.longestStreakDays").value(0))
				.andExpect(jsonPath("$.data.weakestTimeSlot").value(nullValue()))
				.andExpect(jsonPath("$.data.byTimeSlot.length()").value(0));

		// 2) 오늘 포함 3일 연속 달성 + 동률(50.0%) LUNCH(SKIPPED, missed=0) vs BEDTIME(MISSED, missed=1) + OTHER(100%)
		Medication med = medicationRepository.save(Medication.builder()
				.profile(nyProfile)
				.displayName("갑상선약")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build());

		IntakeSchedule lunch = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(nyProfile).medication(med)
				.scheduleType(ScheduleType.TIME_SLOT).timeSlot(TimeSlot.LUNCH)
				.mealTiming(MealTiming.AFTER_MEAL).plannedTime(LocalTime.of(12, 30))
				.startDate(nyToday.minusDays(10)).active(true).build());
		IntakeSchedule bedtime = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(nyProfile).medication(med)
				.scheduleType(ScheduleType.TIME_SLOT).timeSlot(TimeSlot.BEDTIME)
				.mealTiming(MealTiming.ANYTIME).plannedTime(LocalTime.of(22, 0))
				.startDate(nyToday.minusDays(10)).active(true).build());
		IntakeSchedule other = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(nyProfile).medication(med)
				.scheduleType(ScheduleType.EXACT_TIME).plannedTime(LocalTime.of(16, 0))
				.startDate(nyToday.minusDays(10)).active(true).build());

		// D-4: LUNCH SKIPPED, BEDTIME MISSED (둘 다 비달성일)
		saveLog(nyProfile, med, lunch, nyToday.minusDays(4), 12, 30, IntakeStatus.SKIPPED, NY);
		saveLog(nyProfile, med, bedtime, nyToday.minusDays(4), 22, 0, IntakeStatus.MISSED, NY);
		// D-2, D-1, D-0(오늘): 모두 100% TAKEN -> currentStreakDays=3, longestStreakDays=3
		saveLog(nyProfile, med, lunch, nyToday.minusDays(2), 12, 30, IntakeStatus.TAKEN, NY);
		saveLog(nyProfile, med, bedtime, nyToday.minusDays(1), 22, 0, IntakeStatus.TAKEN, NY);
		saveLog(nyProfile, med, other, nyToday, 16, 0, IntakeStatus.TAKEN, NY);

		mockMvc.perform(get("/api/v1/profiles/{profileId}/statistics/insights", nyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, nyToken)
						.param("startDate", nyToday.minusDays(5).toString())
						.param("endDate", nyToday.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.currentStreakDays").value(3))
				.andExpect(jsonPath("$.data.longestStreakDays").value(3))
				.andExpect(jsonPath("$.data.weakestTimeSlot").value("BEDTIME"))
				.andExpect(jsonPath("$.data.byTimeSlot.length()").value(3))
				.andExpect(jsonPath("$.data.byTimeSlot[2].timeSlot").value("OTHER"))
				.andExpect(jsonPath("$.data.byTimeSlot[2].adherenceRate").value(100.0));

		// 3) 역전 기간 및 366일 초과 -> 400 COMMON_INVALID_INPUT
		mockMvc.perform(get("/api/v1/profiles/{profileId}/statistics/insights", nyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, nyToken)
						.param("startDate", nyToday.toString())
						.param("endDate", nyToday.minusDays(1).toString()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/statistics/insights", nyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, nyToken)
						.param("startDate", nyToday.minusDays(365).toString())
						.param("endDate", nyToday.toString()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}

	@Test
	@DisplayName("QA-E2E-3: Export bom=false/true 바이트, CSV Injection 6종+RFC4180, 366일 경계, 대문자 JSON, 미지원 포맷 400 및 null 작성자 무결성")
	void exportBomInjectionPayloadsBoundariesAndNullCheckerResilience() throws Exception {
		User owner = saveUser("qa-p11-f12-owner@phillog.com", "백업소유자", "Asia/Seoul");
		Profile profile = saveProfile(owner, "백업본인", LocalDate.of(1988, 3, 1));
		String ownerToken = bearerToken(owner);

		Medication regMed = medicationRepository.save(Medication.builder()
				.profile(profile).displayName("+위험약물").groupName("-그룹\"A\"")
				.dosageAmount(new BigDecimal("1.50")).dosageUnit(DosageUnit.TABLET).active(true).build());
		Medication prnMed = medicationRepository.save(Medication.builder()
				.profile(profile).displayName("@상비약")
				.dosageAmount(new BigDecimal("1.00")).dosageUnit(DosageUnit.CAPSULE).prn(true).active(true).build());

		LocalDate d = LocalDate.of(2026, 11, 10);
		IntakeSchedule sched = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile).medication(regMed)
				.scheduleType(ScheduleType.EXACT_TIME).plannedTime(LocalTime.of(9, 0))
				.startDate(d).active(true).build());

		// checkedByUser = null (탈퇴 보호자 대리 기록 시뮬레이션) + 수식 주입(\t, \r, =, +, -, @) 및 RFC 4180 따옴표/줄바꿈
		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile).medication(regMed).schedule(sched)
				.scheduledDate(d)
				.scheduledDateTime(d.atTime(9, 0).atZone(KST).toOffsetDateTime())
				.actualTakenAt(d.atTime(9, 5).atZone(KST).toOffsetDateTime())
				.status(IntakeStatus.TAKEN)
				.checkedByUser(null)
				.note("\t=cmd|'/C calc'!A0\n다음줄")
				.build());

		prnIntakeLogRepository.save(PrnIntakeLog.builder()
				.profile(profile).medication(prnMed)
				.checkedByUser(null)
				.takenAt(d.atTime(14, 0).atZone(KST).toOffsetDateTime())
				.dosageAmount(new BigDecimal("1.00"))
				.note("\r+1+1,\"인용\"")
				.build());

		// 1) bom=false CSV -> 선두 UTF-8 BOM 미포함 + 6종 수식 주입 선두 ' 이스케이프 + RFC 4180 따옴표
		MvcResult noBomRes = mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/export", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.param("startDate", "2025-11-19")
						.param("endDate", "2026-11-19")
						.param("format", "csv")
						.param("includePrn", "true")
						.param("bom", "false"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("text/csv;charset=UTF-8"))
				.andReturn();

		byte[] noBomBytes = noBomRes.getResponse().getContentAsByteArray();
		assertThat(noBomBytes[0]).isNotEqualTo((byte) 0xEF);
		String noBomCsv = new String(noBomBytes, StandardCharsets.UTF_8);
		assertThat(noBomCsv).startsWith("type,date,scheduledAt,actualTakenAt,medicationName");
		assertThat(noBomCsv).contains("'+위험약물");
		assertThat(noBomCsv).contains("\"'-그룹\"\"A\"\"\"");
		assertThat(noBomCsv).contains("'@상비약");
		assertThat(noBomCsv).contains("\"'\t=cmd|'/C calc'!A0\n다음줄\"");
		assertThat(noBomCsv).contains("\"'\r+1+1,\"\"인용\"\"\"");

		// 2) 대문자 format=JSON + 정확히 366일 경계 (2025-11-19 ~ 2026-11-19 = 366일) -> 200 OK, null 작성자 NPE 없음
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/export", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.param("startDate", "2025-11-19")
						.param("endDate", "2026-11-19")
						.param("format", "JSON")
						.param("includePrn", "true"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("application/json;charset=UTF-8"))
				.andExpect(jsonPath("$.data.totalCount").value(2))
				.andExpect(jsonPath("$.data.items[0].checkedByUserName").value(nullValue()))
				.andExpect(jsonPath("$.data.items[1].checkedByUserName").value(nullValue()));

		// 3) 367일 초과(2025-11-18 ~ 2026-11-19) -> 400 COMMON_INVALID_INPUT
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/export", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.param("startDate", "2025-11-18")
						.param("endDate", "2026-11-19")
						.param("format", "csv"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 4) 미지원 포맷(xml) -> 400 COMMON_INVALID_INPUT
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/export", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.param("startDate", "2026-11-01")
						.param("endDate", "2026-11-19")
						.param("format", "xml"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}

	private User saveUser(String email, String name, String timezone) {
		return userRepository.save(User.builder()
				.email(email)
				.name(name)
				.authProvider(AuthProvider.LOCAL)
				.timezone(timezone)
				.build());
	}

	private Profile saveProfile(User owner, String name, LocalDate birthDate) {
		return profileRepository.save(Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(RelationshipType.SELF)
				.birthDate(birthDate)
				.gender(Gender.FEMALE)
				.pregnantOrNursing(false)
				.build());
	}

	private void saveLog(
			Profile profile,
			Medication medication,
			IntakeSchedule schedule,
			LocalDate date,
			int hour,
			int minute,
			IntakeStatus status,
			ZoneId zoneId
	) {
		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile)
				.medication(medication)
				.schedule(schedule)
				.scheduledDate(date)
				.scheduledDateTime(date.atTime(hour, minute).atZone(zoneId).toOffsetDateTime())
				.actualTakenAt(status == IntakeStatus.TAKEN
						? date.atTime(hour, minute + 5).atZone(zoneId).toOffsetDateTime()
						: null)
				.status(status)
				.build());
	}

	private String bearerToken(User user) {
		return "Bearer " + jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
	}
}
