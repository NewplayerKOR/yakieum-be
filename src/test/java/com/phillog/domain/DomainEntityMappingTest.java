package com.phillog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDataSource;
import com.phillog.domain.drug.entity.DrugDurCache;
import com.phillog.domain.drug.entity.DurContraindicatedTarget;
import com.phillog.domain.drug.repository.DrugCacheRepository;
import com.phillog.domain.drug.repository.DrugDurCacheRepository;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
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
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.config.JpaConfig;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceUnitUtil;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.ActiveProfiles;

/**
 * 7개 핵심 도메인 엔티티, 연관관계(LAZY), JSON 매핑 및 Repository 쿼리 검증을 위한 @DataJpaTest 슬라이스 테스트.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@ActiveProfiles("test")
class DomainEntityMappingTest {

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private ProfileRepository profileRepository;

	@Autowired
	private ProfileShareRepository profileShareRepository;

	@Autowired
	private DrugCacheRepository drugCacheRepository;

	@Autowired
	private DrugDurCacheRepository drugDurCacheRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private EntityManager entityManager;

	@Test
	@DisplayName("User, Profile, ProfileShare 엔티티를 저장·조회하고 LAZY 로딩 및 공유 수락 플로우를 검증한다")
	void saveAndLoadUserProfileAndShare() {
		User owner = userRepository.save(User.builder()
				.email("owner@phillog.com")
				.passwordHash("$2a$10$hashedPassword")
				.name("김보호")
				.authProvider(AuthProvider.LOCAL)
				.build());

		User caregiver = userRepository.save(User.builder()
				.email("caregiver@phillog.com")
				.name("박간병")
				.authProvider(AuthProvider.KAKAO)
				.providerId("kakao-12345")
				.build());

		Profile parentProfile = profileRepository.save(Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.birthDate(LocalDate.of(1952, 3, 15))
				.gender(Gender.FEMALE)
				.allergyMemo("아스피린, 페니실린 알레르기")
				.build());

		ProfileShare share = ProfileShare.builder()
				.profile(parentProfile)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.inviteCode("INV-987654321")
				.inviteExpiresAt(OffsetDateTime.now().plusDays(1))
				.build();
		share.accept(caregiver);
		profileShareRepository.save(share);

		entityManager.flush();
		entityManager.clear();

		Profile loadedProfile = profileRepository.findById(parentProfile.getId()).orElseThrow();
		PersistenceUnitUtil unitUtil = entityManager.getEntityManagerFactory().getPersistenceUnitUtil();

		// @ManyToOne(fetch = FetchType.LAZY) 동작 검증
		assertThat(unitUtil.isLoaded(loadedProfile, "ownerUser")).isFalse();
		assertThat(loadedProfile.getMorningSlotTime()).isEqualTo(LocalTime.of(8, 0));
		assertThat(loadedProfile.getMissedThresholdMinutes()).isEqualTo(120);
		assertThat(loadedProfile.getCreatedAt()).isNotNull();

		List<ProfileShare> alertTargets = profileShareRepository.findAcceptedAlertTargetsByProfileId(parentProfile.getId());
		assertThat(alertTargets).hasSize(1);
		assertThat(alertTargets.getFirst().getSharedUser().getEmail()).isEqualTo("caregiver@phillog.com");
	}

	@Test
	@DisplayName("DrugCache 엔티티의 @JdbcTypeCode(SqlTypes.JSON) rawPayload 직렬화 및 역직렬화가 정상 동작한다")
	void saveAndLoadDrugCacheWithJsonPayload() {
		DrugCache drugCache = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("202200407")
				.itemName("타이레놀정500밀리그람(아세트아미노펜)")
				.entpName("한국존슨앤드존슨판매(유)")
				.efcyQesitm("감기로 인한 발열 및 통증, 두통")
				.atpnWarnQesitm("매일 세 잔 이상 정기적으로 술을 마시는 사람이 이 약을 복용해야 할 경우 의사 또는 약사와 상의하십시오.")
				.rawPayload(Map.of(
						"itemSeq", "202200407",
						"bizrno", "1068112345",
						"openDe", "20220120"
				))
				.build());

		entityManager.flush();
		entityManager.clear();

		DrugCache found = drugCacheRepository.findByItemSeq("202200407").orElseThrow();
		assertThat(found.getId()).isEqualTo(drugCache.getId());
		assertThat(found.getRawPayload())
				.containsEntry("itemSeq", "202200407")
				.containsEntry("bizrno", "1068112345");

		List<DrugCache> searched = drugCacheRepository.findByItemNameContainingIgnoreCaseOrderByItemNameAsc("타이레놀");
		assertThat(searched).hasSize(1);
	}

	@Test
	@DisplayName("DrugDurCache 엔티티의 contraindicatedItems JSONB 직렬화 및 역직렬화가 H2/PostgreSQL 환경에서 정상 동작한다")
	void saveAndLoadDrugDurCacheWithJsonbList() {
		DrugDurCache durCache = drugDurCacheRepository.save(DrugDurCache.builder()
				.itemSeq("200808876")
				.ageTabooContent("12세 미만 소아 금기")
				.pregnancyTabooContent("2등급: 명확한 임상적 근거가 있는 경우만 사용")
				.efficacyGroupCode("G101")
				.efficacyGroupName("혈압강하제")
				.contraindicatedItems(List.of(
						new DurContraindicatedTarget(
								"199900111",
								"충돌약물정",
								"M999",
								"충돌성분",
								"저혈압 위험 증가",
								"병용금기"
						)
				))
				.rawPayload(Map.of("concomitantCount", 1))
				.build());

		entityManager.flush();
		entityManager.clear();

		DrugDurCache found = drugDurCacheRepository.findByItemSeq("200808876").orElseThrow();
		assertThat(found.getId()).isEqualTo(durCache.getId());
		assertThat(found.getEfficacyGroupName()).isEqualTo("혈압강하제");
		assertThat(found.getContraindicatedItems()).hasSize(1);
		assertThat(found.getContraindicatedItems().getFirst().mixtureItemSeq()).isEqualTo("199900111");
		assertThat(found.getContraindicatedItems().getFirst().prohbtContent()).isEqualTo("저혈압 위험 증가");
		assertThat(found.getCreatedAt()).isNotNull();
	}

	@Test
	@DisplayName("Medication, IntakeSchedule, IntakeLog 저장 및 JOIN FETCH 조회, 수량 차감/복원, Specification 검색을 검증한다")
	void saveAndQueryMedicationScheduleAndIntakeLog() {
		User user = userRepository.save(User.builder()
				.email("self@phillog.com")
				.name("이본인")
				.build());

		Profile selfProfile = profileRepository.save(Profile.builder()
				.ownerUser(user)
				.name("나")
				.relationship(RelationshipType.SELF)
				.build());

		Medication medication = medicationRepository.save(Medication.builder()
				.profile(selfProfile)
				.displayName("아침 혈압약")
				.groupName("고혈압약")
				.dosageAmount(new BigDecimal("1.50"))
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("30.00"))
				.remainingQuantity(new BigDecimal("30.00"))
				.instructionsMemo("식후 30분 복용")
				.build());

		IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.medication(medication)
				.profile(selfProfile)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 30))
				.startDate(LocalDate.of(2026, 11, 1))
				.build());

		LocalDate today = LocalDate.of(2026, 11, 9);
		IntakeLog log = intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(selfProfile)
				.medication(medication)
				.scheduledDate(today)
				.scheduledDateTime(OffsetDateTime.now())
				.build());

		// 복용 완료(TAKEN) 및 수량 차감
		log.markTaken(user, OffsetDateTime.now(), "정상 복용");
		medication.deductQuantity();
		entityManager.flush();
		entityManager.clear();

		List<IntakeLog> dailyLogs = intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(
				selfProfile.getId(),
				today
		);
		assertThat(dailyLogs).hasSize(1);

		IntakeLog loadedLog = dailyLogs.getFirst();
		assertThat(jakarta.persistence.Persistence.getPersistenceUtil().isLoaded(loadedLog.getMedication())).isTrue();
		assertThat(loadedLog.getStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(loadedLog.getMedication().getDisplayName()).isEqualTo("아침 혈압약");
		assertThat(loadedLog.getMedication().getGroupName()).isEqualTo("고혈압약");
		assertThat(loadedLog.getMedication().getRemainingQuantity()).isEqualByComparingTo("28.50");
		assertThat(loadedLog.getCheckedByUser().getEmail()).isEqualTo("self@phillog.com");

		entityManager.clear();
		List<IntakeSchedule> fetchedSchedules = intakeScheduleRepository
				.findAllWithMedicationByProfileIdAndActive(selfProfile.getId(), true);
		assertThat(fetchedSchedules).hasSize(1);
		assertThat(jakarta.persistence.Persistence.getPersistenceUtil().isLoaded(fetchedSchedules.getFirst().getMedication()))
				.isTrue();
		assertThat(fetchedSchedules.getFirst().getMedication().getGroupName()).isEqualTo("고혈압약");

		entityManager.clear();
		List<IntakeLog> rangeLogs = intakeLogRepository
				.findAllWithMedicationByProfileIdAndScheduledDateBetween(selfProfile.getId(), today, today);
		assertThat(rangeLogs).hasSize(1);
		assertThat(jakarta.persistence.Persistence.getPersistenceUtil().isLoaded(rangeLogs.getFirst().getMedication()))
				.isTrue();
		assertThat(rangeLogs.getFirst().getMedication().getGroupName()).isEqualTo("고혈압약");

		// JpaSpecificationExecutor 동적 조건 검색 검증
		Specification<IntakeLog> takenSpec = (root, query, cb) -> cb.and(
				cb.equal(root.get("profile").get("id"), selfProfile.getId()),
				cb.equal(root.get("status"), IntakeStatus.TAKEN)
		);
		List<IntakeLog> specResult = intakeLogRepository.findAll(takenSpec);
		assertThat(specResult).hasSize(1);
	}

	@Test
	@DisplayName("동일 스케줄과 동일 일자의 IntakeLog 중복 저장 시 Unique 제약 조건(uk_intake_logs_schedule_date) 예외가 발생한다")
	void duplicateIntakeLogThrowsConstraintViolation() {
		User user = userRepository.save(User.builder()
				.email("dup@phillog.com")
				.name("중복검증")
				.build());

		Profile profile = profileRepository.save(Profile.builder()
				.ownerUser(user)
				.name("나")
				.build());

		Medication medication = medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("비타민D")
				.build());

		IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.medication(medication)
				.profile(profile)
				.plannedTime(LocalTime.of(13, 0))
				.startDate(LocalDate.of(2026, 11, 1))
				.build());

		LocalDate targetDate = LocalDate.of(2026, 11, 9);
		intakeLogRepository.saveAndFlush(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(targetDate)
				.scheduledDateTime(OffsetDateTime.now())
				.build());

		assertThatThrownBy(() -> intakeLogRepository.saveAndFlush(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(targetDate)
				.scheduledDateTime(OffsetDateTime.now())
				.build()))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("Profile.pregnantOrNursing 및 DrugCache.dataSource DB @ColumnDefault 적용 시 컬럼 생략 Native INSERT도 기본값으로 저장된다")
	void columnDefaultsPopulateOmittedNotNullColumns() {
		User user = userRepository.saveAndFlush(User.builder()
				.email("default-col@phillog.com")
				.name("기본값검증")
				.build());

		entityManager.createNativeQuery("""
				INSERT INTO profiles (
				    owner_user_id, name, relationship,
				    morning_slot_time, lunch_slot_time, dinner_slot_time, bedtime_slot_time,
				    missed_threshold_minutes, created_at, updated_at
				) VALUES (
				    :ownerUserId, '기본값프로필', 'SELF',
				    TIME '08:00:00', TIME '12:30:00', TIME '18:30:00', TIME '22:30:00',
				    120, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
				)
				""")
				.setParameter("ownerUserId", user.getId())
				.executeUpdate();

		entityManager.createNativeQuery("""
				INSERT INTO drug_caches (
				    item_seq, item_name, last_synced_at, created_at, updated_at
				) VALUES (
				    '202600999', '기본출처약물', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
				)
				""")
				.executeUpdate();

		entityManager.flush();
		entityManager.clear();

		Profile loadedProfile = profileRepository.findAll().stream()
				.filter(p -> "기본값프로필".equals(p.getName()))
				.findFirst()
				.orElseThrow();
		assertThat(loadedProfile.isPregnantOrNursing()).isFalse();

		DrugCache loadedDrug = drugCacheRepository.findByItemSeq("202600999").orElseThrow();
		assertThat(loadedDrug.getDataSource()).isEqualTo(DrugDataSource.EASY_DRUG);
	}

	@Test
	@DisplayName("Medication.groupName 영속화 및 프로필별 고유 그룹명 조회 쿼리(activeOnly 분기·공백 제외·오름차순)를 검증한다")
	void saveMedicationGroupNameAndQueryDistinctGroups() {
		User user = userRepository.save(User.builder()
				.email("group-query@phillog.com")
				.name("그룹테스트")
				.build());

		Profile profile = profileRepository.save(Profile.builder()
				.ownerUser(user)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.build());

		medicationRepository.saveAll(List.of(
				Medication.builder().profile(profile).displayName("코싹정").groupName("비염약").active(true).build(),
				Medication.builder().profile(profile).displayName("시잘정").groupName("비염약").active(true).build(),
				Medication.builder().profile(profile).displayName("노바스크").groupName("고혈압약").active(true).build(),
				Medication.builder().profile(profile).displayName("과거항생제").groupName("감기약").active(false).build(),
				Medication.builder().profile(profile).displayName("비타민C").groupName(null).active(true).build()
		));

		entityManager.flush();
		entityManager.clear();

		assertThat(medicationRepository.findDistinctGroupNamesByProfileIdAndActiveTrue(profile.getId()))
				.containsExactly("고혈압약", "비염약");
		assertThat(medicationRepository.findDistinctGroupNamesByProfileId(profile.getId()))
				.containsExactly("감기약", "고혈압약", "비염약");
	}
}
