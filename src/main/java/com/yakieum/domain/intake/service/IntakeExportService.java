package com.yakieum.domain.intake.service;

import com.yakieum.domain.intake.dto.IntakeExportItemResponse;
import com.yakieum.domain.intake.dto.IntakeExportResponse;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.PrnIntakeLog;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기간별 정기·PRN 복약 이력의 CSV/JSON 백업 내보내기를 담당하는 서비스이다 (SRS.md 5.13절 F12, API_SPEC.md 13.3절).
 *
 * <p>{@code VIEWER} 이상 권한으로 윤년 포함 최대 366일 구간을 조회해 단일 시간순으로 병합하며,
 * CSV 직렬화 시 Excel 한글 호환용 UTF-8 BOM 선택 삽입, CSV 수식 인젝션 방어, RFC 4180 이스케이프를 적용한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntakeExportService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	// 윤년 1년치를 온전히 내보낼 수 있도록 양 끝일 포함 최대 366일로 상한을 제한한다.
	private static final long MAX_EXPORT_DAYS = 366L;
	// CSV 내보내기 11개 컬럼 헤더이며 직렬화 순서와 반드시 일치시킨다.
	private static final String CSV_HEADER =
			"type,date,scheduledAt,actualTakenAt,medicationName,groupName,dosageAmount,dosageUnit,status,checkedByUserName,note";
	private static final String CRLF = "\r\n";

	private final ProfileAccessValidator profileAccessValidator;
	private final UserRepository userRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final PrnIntakeLogRepository prnIntakeLogRepository;

	/**
	 * 요청 포맷 문자열을 대소문자 무관하게 검증·정규화한다({@code null}·공백이면 기본값 {@link ExportFormat#CSV}).
	 *
	 * @param rawFormat 요청 쿼리 파라미터 문자열({@code "csv"} 또는 {@code "json"})
	 * @return 정규화된 내보내기 포맷 열거형
	 * @throws BusinessException 지원하지 않는 포맷 문자열이면 예외를 발생시킨다.
	 */
	public ExportFormat parseFormat(String rawFormat) {
		if (rawFormat == null || rawFormat.isBlank()) {
			return ExportFormat.CSV;
		}
		String normalized = rawFormat.trim().toLowerCase(Locale.ROOT);
		return switch (normalized) {
			case "csv" -> ExportFormat.CSV;
			case "json" -> ExportFormat.JSON;
			default -> throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"지원하지 않는 내보내기 형식입니다. 'csv' 또는 'json'만 허용됩니다."
			);
		};
	}

	/**
	 * 지정 기간(최대 366일)의 정기 복약 기록과 선택적 PRN 복약 기록을 통합 정렬해 JSON 응답 DTO로 반환한다.
	 *
	 * @param userId 조회를 요청하는 인증 회원 ID({@code VIEWER} 이상 권한 필요)
	 * @param profileId 대상 프로필 ID
	 * @param startDate 조회 시작일(필수)
	 * @param endDate 조회 종료일(필수, 시작일 이후, 양 끝일 포함 최대 366일)
	 * @param includePrn {@code true}이면 PRN 복용 이력을 함께 병합한다.
	 * @return 통합 정렬된 복약 이력 내보내기 응답 DTO
	 * @throws BusinessException 기간이 누락·역전되었거나 366일을 초과하면 예외를 발생시킨다.
	 */
	public IntakeExportResponse exportAsJson(
			Long userId,
			Long profileId,
			LocalDate startDate,
			LocalDate endDate,
			boolean includePrn
	) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		validateDateRange(startDate, endDate);

		ZoneId zoneId = resolveZoneId(userId, profile);
		List<IntakeExportItemResponse> items = collectExportItems(profileId, startDate, endDate, includePrn, zoneId);
		return new IntakeExportResponse(
				profileId,
				startDate,
				endDate,
				includePrn,
				items.size(),
				items
		);
	}

	/**
	 * 지정 기간의 정기·PRN 복약 이력을 UTF-8 CSV 바이트 배열로 직렬화한다.
	 *
	 * <p>{@code includeBom}이 {@code true}이면 Microsoft Excel에서 한글 깨짐을 방지하기 위해
	 * 선두에 UTF-8 BOM({@code \uFEFF})을 삽입한다. 행 구분자는 RFC 4180 표준인 {@code CRLF}를 사용하고,
	 * 모든 셀은 {@link #escapeCsvCell(String)}으로 수식 인젝션 방어와 따옴표 이스케이프를 거친다.
	 *
	 * @param userId 조회를 요청하는 인증 회원 ID({@code VIEWER} 이상 권한 필요)
	 * @param profileId 대상 프로필 ID
	 * @param startDate 조회 시작일
	 * @param endDate 조회 종료일
	 * @param includePrn {@code true}이면 PRN 복용 이력을 포함한다.
	 * @param includeBom {@code true}이면 UTF-8 BOM 바이트를 파일 선두에 포함한다.
	 * @return UTF-8로 인코딩된 CSV 바이트 배열
	 */
	public byte[] exportAsCsv(
			Long userId,
			Long profileId,
			LocalDate startDate,
			LocalDate endDate,
			boolean includePrn,
			boolean includeBom
	) {
		IntakeExportResponse exportData = exportAsJson(userId, profileId, startDate, endDate, includePrn);
		StringBuilder sb = new StringBuilder();
		if (includeBom) {
			sb.append('\uFEFF');
		}
		sb.append(CSV_HEADER).append(CRLF);
		for (IntakeExportItemResponse item : exportData.items()) {
			sb.append(escapeCsvCell(item.type())).append(',')
					.append(escapeCsvCell(item.date() != null ? item.date().toString() : null)).append(',')
					.append(escapeCsvCell(item.scheduledAt() != null ? item.scheduledAt().toString() : null)).append(',')
					.append(escapeCsvCell(item.actualTakenAt() != null ? item.actualTakenAt().toString() : null)).append(',')
					.append(escapeCsvCell(item.medicationName())).append(',')
					.append(escapeCsvCell(item.groupName())).append(',')
					.append(escapeCsvCell(item.dosageAmount() != null ? item.dosageAmount().toPlainString() : null)).append(',')
					.append(escapeCsvCell(item.dosageUnit() != null ? item.dosageUnit().name() : null)).append(',')
					.append(escapeCsvCell(item.status())).append(',')
					.append(escapeCsvCell(item.checkedByUserName())).append(',')
					.append(escapeCsvCell(item.note()))
					.append(CRLF);
		}
		return sb.toString().getBytes(StandardCharsets.UTF_8);
	}

	/**
	 * CSV 수식 인젝션(Formula Injection) 방어 및 RFC 4180 따옴표 이스케이프를 적용한다.
	 *
	 * <p>셀 첫 문자가 {@code =}, {@code +}, {@code -}, {@code @}, {@code \t}, {@code \r} 중 하나이면
	 * 스프레드시트 앱이 수식·명령으로 실행하지 못하도록 앞에 작은따옴표({@code '})를 접두한다.
	 * 이후 쉼표·따옴표·개행이 포함된 셀은 큰따옴표로 감싸고 내부 큰따옴표를 {@code ""}로 이스케이프한다.
	 */
	static String escapeCsvCell(String raw) {
		if (raw == null || raw.isEmpty()) {
			return "";
		}
		String sanitized = raw;
		char first = sanitized.charAt(0);
		if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
			sanitized = "'" + sanitized;
		}
		boolean needsQuotes = sanitized.indexOf(',') >= 0
				|| sanitized.indexOf('"') >= 0
				|| sanitized.indexOf('\n') >= 0
				|| sanitized.indexOf('\r') >= 0;
		if (!needsQuotes) {
			return sanitized;
		}
		return "\"" + sanitized.replace("\"", "\"\"") + "\"";
	}

	private void validateDateRange(LocalDate startDate, LocalDate endDate) {
		if (startDate == null || endDate == null) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "조회 시작일과 종료일은 필수입니다.");
		}
		if (endDate.isBefore(startDate)) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "종료일은 시작일 이후여야 합니다.");
		}
		long inclusiveDays = ChronoUnit.DAYS.between(startDate, endDate) + 1L;
		if (inclusiveDays > MAX_EXPORT_DAYS) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"내보내기 기간은 최대 366일까지 가능합니다."
			);
		}
	}

	/**
	 * 기간 내 정기 복약 기록({@code REGULAR})과 선택적 PRN 복약 기록({@code PRN})을 조회·매핑해 단일 목록으로 병합 정렬한다.
	 *
	 * <p>PRN 기록은 {@code zoneId} 기준 반개구간 {@code [startDate 00:00, (endDate + 1) 00:00)}으로 조회하며
	 * {@code scheduledAt = null}, {@code status = "TAKEN"}으로 정규화한다. 최종 목록은 일자 오름차순 ->
	 * 기준 시각({@code scheduledAt} 우선, PRN은 {@code actualTakenAt}) 오름차순 -> {@code REGULAR} 우선순으로 정렬한다.
	 */
	private List<IntakeExportItemResponse> collectExportItems(
			Long profileId,
			LocalDate startDate,
			LocalDate endDate,
			boolean includePrn,
			ZoneId zoneId
	) {
		// 1. 정기 복약 기록을 연관 상세와 함께 일괄 조회해 REGULAR 항목으로 변환한다.
		List<IntakeLog> regularLogs = safeList(
				intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDateBetween(
						profileId,
						startDate,
						endDate
				)
		);

		List<IntakeExportItemResponse> items = new ArrayList<>(regularLogs.size());
		for (IntakeLog log : regularLogs) {
			items.add(new IntakeExportItemResponse(
					"REGULAR",
					log.getScheduledDate(),
					log.getScheduledDateTime(),
					log.getActualTakenAt(),
					log.getMedication().getDisplayName(),
					log.getMedication().getGroupName(),
					log.getMedication().getDosageAmount(),
					log.getMedication().getDosageUnit(),
					log.getStatus().name(),
					log.getCheckedByUser() != null ? log.getCheckedByUser().getName() : null,
					log.getNote()
			));
		}

		// 2. includePrn=true이면 요청자 타임존 일자 경계 반개구간으로 PRN 이력을 추가 병합한다.
		if (includePrn) {
			OffsetDateTime rangeStart = startDate.atStartOfDay(zoneId).toOffsetDateTime();
			OffsetDateTime rangeEndExclusive = endDate.plusDays(1).atStartOfDay(zoneId).toOffsetDateTime();
			List<PrnIntakeLog> prnLogs = safeList(
					prnIntakeLogRepository.findAllWithDetailsByProfileIdAndTakenAtRange(
							profileId,
							rangeStart,
							rangeEndExclusive
					)
			);
			for (PrnIntakeLog prn : prnLogs) {
				LocalDate localDate = prn.getTakenAt().atZoneSameInstant(zoneId).toLocalDate();
				items.add(new IntakeExportItemResponse(
						"PRN",
						localDate,
						null,
						prn.getTakenAt(),
						prn.getMedication().getDisplayName(),
						prn.getMedication().getGroupName(),
						prn.getDosageAmount(),
						prn.getMedication().getDosageUnit(),
						"TAKEN",
						prn.getCheckedByUser() != null ? prn.getCheckedByUser().getName() : null,
						prn.getNote()
				));
			}
		}

		// 3. 일자 -> 예정·복용 시각 -> REGULAR 우선 순으로 결정론적 정렬을 수행한다.
		items.sort(Comparator.comparing(IntakeExportItemResponse::date)
				.thenComparing(
						item -> item.scheduledAt() != null ? item.scheduledAt() : item.actualTakenAt(),
						Comparator.nullsLast(Comparator.naturalOrder())
				)
				.thenComparing(item -> "REGULAR".equals(item.type()) ? 0 : 1));
		return items;
	}

	/**
	 * PRN 일자 경계 환산에 사용할 타임존을 요청자 -> 프로필 소유자 -> {@code Asia/Seoul} 순으로 결정한다.
	 */
	private ZoneId resolveZoneId(Long userId, Profile profile) {
		if (userId != null && userRepository != null) {
			ZoneId requesterZone = userRepository.findById(userId)
					.map(User::resolveZoneId)
					.orElse(null);
			if (requesterZone != null) {
				return requesterZone;
			}
		}
		if (profile != null && profile.getOwnerUser() != null) {
			return profile.getOwnerUser().resolveZoneId();
		}
		return DEFAULT_ZONE_ID;
	}

	private static <T> List<T> safeList(List<T> input) {
		return input != null ? input : List.of();
	}

	/**
	 * 지원하는 복약 이력 내보내기 포맷 열거형이다.
	 */
	public enum ExportFormat {
		CSV,
		JSON
	}
}
