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
 * 복약 이력 CSV/JSON 백업 내보내기 서비스 (SRS.md 5.13절 F12, API_SPEC.md 13.3절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntakeExportService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	private static final long MAX_EXPORT_DAYS = 366L;
	private static final String CSV_HEADER =
			"type,date,scheduledAt,actualTakenAt,medicationName,groupName,dosageAmount,dosageUnit,status,checkedByUserName,note";
	private static final String CRLF = "\r\n";

	private final ProfileAccessValidator profileAccessValidator;
	private final UserRepository userRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final PrnIntakeLogRepository prnIntakeLogRepository;

	/**
	 * 요청 포맷 문자열을 검증하고 정규화한다("csv" 또는 "json").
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
	 * 지정 기간의 정기·PRN 복약 이력을 표준 DTO 응답으로 집계 반환한다.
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
	 * 지정 기간의 정기·PRN 복약 이력을 CSV 바이트 배열로 생성한다(UTF-8 BOM 및 CSV Injection 방어 포함).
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
	 * CSV Injection(수식 주입) 방어 및 RFC 4180 따옴표 이스케이프를 적용한다.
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

	private List<IntakeExportItemResponse> collectExportItems(
			Long profileId,
			LocalDate startDate,
			LocalDate endDate,
			boolean includePrn,
			ZoneId zoneId
	) {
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

		items.sort(Comparator.comparing(IntakeExportItemResponse::date)
				.thenComparing(
						item -> item.scheduledAt() != null ? item.scheduledAt() : item.actualTakenAt(),
						Comparator.nullsLast(Comparator.naturalOrder())
				)
				.thenComparing(item -> "REGULAR".equals(item.type()) ? 0 : 1));
		return items;
	}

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
	 * 지원하는 복약 이력 내보내기 포맷 열거형.
	 */
	public enum ExportFormat {
		CSV,
		JSON
	}
}
