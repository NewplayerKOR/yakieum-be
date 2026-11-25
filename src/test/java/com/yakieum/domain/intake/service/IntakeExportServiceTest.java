package com.yakieum.domain.intake.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.dto.IntakeExportResponse;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.entity.PrnIntakeLog;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.intake.service.IntakeExportService.ExportFormat;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * IntakeExportService 단위 테스트.
 */
class IntakeExportServiceTest {

	private ProfileAccessValidator profileAccessValidator;
	private UserRepository userRepository;
	private IntakeLogRepository intakeLogRepository;
	private PrnIntakeLogRepository prnIntakeLogRepository;
	private IntakeExportService exportService;

	private User owner;
	private Profile profile;
	private Medication regularMed;
	private Medication prnMed;
	private IntakeSchedule schedule;

	@BeforeEach
	void setUp() {
		profileAccessValidator = mock(ProfileAccessValidator.class);
		userRepository = mock(UserRepository.class);
		intakeLogRepository = mock(IntakeLogRepository.class);
		prnIntakeLogRepository = mock(PrnIntakeLogRepository.class);
		exportService = new IntakeExportService(
				profileAccessValidator,
				userRepository,
				intakeLogRepository,
				prnIntakeLogRepository
		);

		owner = User.builder()
				.email("owner@phillog.com")
				.name("김보호")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(owner, "id", 1L);

		profile = Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.build();
		ReflectionTestUtils.setField(profile, "id", 12L);

		regularMed = Medication.builder()
				.profile(profile)
				.displayName("혈압약")
				.groupName("고혈압,만성")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.build();
		ReflectionTestUtils.setField(regularMed, "id", 201L);

		prnMed = Medication.builder()
				.profile(profile)
				.displayName("타이레놀 500mg")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.prn(true)
				.build();
		ReflectionTestUtils.setField(prnMed, "id", 205L);

		schedule = IntakeSchedule.builder()
				.profile(profile)
				.medication(regularMed)
				.scheduleType(ScheduleType.EXACT_TIME)
				.plannedTime(LocalTime.of(8, 0))
				.startDate(LocalDate.of(2026, 11, 1))
				.build();

		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
	}

	@Test
	@DisplayName("CSV 내보내기 시 UTF-8 BOM 포함/미포함, CSV Injection 방어 및 RFC 4180 따옴표 이스케이프를 정확히 적용한다")
	void exportAsCsvHandlesBomAndInjectionAndRfc4180() {
		LocalDate start = LocalDate.of(2026, 11, 1);
		LocalDate end = LocalDate.of(2026, 11, 10);

		IntakeLog regularLog = IntakeLog.builder()
				.profile(profile)
				.medication(regularMed)
				.schedule(schedule)
				.scheduledDate(LocalDate.of(2026, 11, 2))
				.scheduledDateTime(OffsetDateTime.parse("2026-11-02T08:00:00+09:00"))
				.actualTakenAt(OffsetDateTime.parse("2026-11-02T08:05:00+09:00"))
				.status(IntakeStatus.TAKEN)
				.checkedByUser(owner)
				.note("=HYPERLINK(\"http://evil\",\"click\"), \"메모\"")
				.build();

		PrnIntakeLog prnLog = PrnIntakeLog.builder()
				.profile(profile)
				.medication(prnMed)
				.checkedByUser(owner)
				.takenAt(OffsetDateTime.parse("2026-11-02T14:00:00+09:00"))
				.dosageAmount(new BigDecimal("1.00"))
				.note("+SUM(1,2)")
				.build();

		when(intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDateBetween(12L, start, end))
				.thenReturn(List.of(regularLog));
		when(prnIntakeLogRepository.findAllWithDetailsByProfileIdAndTakenAtRange(eq(12L), any(), any()))
				.thenReturn(List.of(prnLog));

		byte[] withBom = exportService.exportAsCsv(1L, 12L, start, end, true, true);
		assertThat(withBom[0]).isEqualTo((byte) 0xEF);
		assertThat(withBom[1]).isEqualTo((byte) 0xBB);
		assertThat(withBom[2]).isEqualTo((byte) 0xBF);

		String csvText = new String(withBom, 3, withBom.length - 3, StandardCharsets.UTF_8);
		assertThat(csvText).startsWith(
				"type,date,scheduledAt,actualTakenAt,medicationName,groupName,dosageAmount,dosageUnit,status,checkedByUserName,note\r\n"
		);
		assertThat(csvText).contains("\"고혈압,만성\"");
		assertThat(csvText).contains("\"'=HYPERLINK(\"\"http://evil\"\",\"\"click\"\"), \"\"메모\"\"\"");
		assertThat(csvText).contains("\"'+" + "SUM(1,2)\"");

		byte[] withoutBom = exportService.exportAsCsv(1L, 12L, start, end, false, false);
		assertThat(withoutBom[0]).isNotEqualTo((byte) 0xEF);
		String noPrnCsv = new String(withoutBom, StandardCharsets.UTF_8);
		assertThat(noPrnCsv).contains("REGULAR");
		assertThat(noPrnCsv).doesNotContain("PRN,");
	}

	@Test
	@DisplayName("escapeCsvCell은 6개 수식 주입 접두 문자(=, +, -, @, \\t, \\r)를 선두 작은따옴표로 방어한다")
	void escapeCsvCellDefendsAllInjectionPrefixes() {
		assertThat(IntakeExportService.escapeCsvCell("=1+1")).isEqualTo("'=1+1");
		assertThat(IntakeExportService.escapeCsvCell("+1+1")).isEqualTo("'+1+1");
		assertThat(IntakeExportService.escapeCsvCell("-1+1")).isEqualTo("'-1+1");
		assertThat(IntakeExportService.escapeCsvCell("@SUM(A1)")).isEqualTo("'@SUM(A1)");
		assertThat(IntakeExportService.escapeCsvCell("\tcmd")).isEqualTo("'\tcmd");
		assertThat(IntakeExportService.escapeCsvCell("\rcmd")).isEqualTo("\"'\rcmd\"");
	}

	@Test
	@DisplayName("includePrn=false로 JSON 내보내기 시 PRN 리포지토리를 조회하지 않고 정기 이력만 반환한다")
	void exportAsJsonExcludesPrnWhenDisabled() {
		LocalDate start = LocalDate.of(2026, 11, 1);
		LocalDate end = LocalDate.of(2026, 11, 5);
		when(intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDateBetween(12L, start, end))
				.thenReturn(List.of());

		IntakeExportResponse response = exportService.exportAsJson(1L, 12L, start, end, false);

		assertThat(response.includePrn()).isFalse();
		assertThat(response.totalCount()).isZero();
		verifyNoInteractions(prnIntakeLogRepository);
	}

	@Test
	@DisplayName("366일 초과, 날짜 역전, 미지원 format 요청 시 400 COMMON_INVALID_INPUT을 반환한다")
	void exportValidatesRangeAndFormat() {
		LocalDate start = LocalDate.of(2025, 1, 1);
		LocalDate overLimitEnd = start.plusDays(366);

		assertThatThrownBy(() -> exportService.exportAsJson(1L, 12L, start, overLimitEnd, true))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);

		assertThatThrownBy(() -> exportService.exportAsJson(
				1L, 12L, LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 1), true))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);

		assertThat(exportService.parseFormat("JSON")).isEqualTo(ExportFormat.JSON);
		assertThat(exportService.parseFormat("csv")).isEqualTo(ExportFormat.CSV);
		assertThatThrownBy(() -> exportService.parseFormat("xlsx"))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);
	}
}
