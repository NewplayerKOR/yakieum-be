package com.phillog.domain.intake.controller;

import com.phillog.domain.intake.dto.IntakeExportResponse;
import com.phillog.domain.intake.service.IntakeExportService;
import com.phillog.domain.intake.service.IntakeExportService.ExportFormat;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.security.CustomUserPrincipal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 복약 이력 CSV/JSON 백업 내보내기 엔드포인트 컨트롤러 (SRS.md 5.13절 F12, API_SPEC.md 13.3절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/intake-logs")
@RequiredArgsConstructor
public class IntakeExportController {

	private static final MediaType MEDIA_TYPE_TEXT_CSV_UTF8 =
			new MediaType("text", "csv", StandardCharsets.UTF_8);
	private static final MediaType MEDIA_TYPE_JSON_UTF8 =
			new MediaType("application", "json", StandardCharsets.UTF_8);

	private final IntakeExportService intakeExportService;

	/**
	 * 복약 이력 CSV/JSON 백업 내보내기 (GET /api/v1/profiles/{profileId}/intake-logs/export).
	 */
	@GetMapping("/export")
	public ResponseEntity<?> exportIntakeLogs(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
			@RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
			@RequestParam(value = "format", defaultValue = "csv") String format,
			@RequestParam(value = "includePrn", defaultValue = "true") boolean includePrn,
			@RequestParam(value = "bom", defaultValue = "true") boolean bom
	) {
		ExportFormat exportFormat = intakeExportService.parseFormat(format);
		String baseFilename = "phill-log-intake-" + profileId + "-" + startDate + "_" + endDate;

		if (exportFormat == ExportFormat.CSV) {
			byte[] csvBytes = intakeExportService.exportAsCsv(
					principal.userId(),
					profileId,
					startDate,
					endDate,
					includePrn,
					bom
			);
			return ResponseEntity.ok()
					.contentType(MEDIA_TYPE_TEXT_CSV_UTF8)
					.header(
							HttpHeaders.CONTENT_DISPOSITION,
							"attachment; filename=\"" + baseFilename + ".csv\""
					)
					.body(csvBytes);
		}

		IntakeExportResponse exportResponse = intakeExportService.exportAsJson(
				principal.userId(),
				profileId,
				startDate,
				endDate,
				includePrn
		);
		return ResponseEntity.ok()
				.contentType(MEDIA_TYPE_JSON_UTF8)
				.header(
						HttpHeaders.CONTENT_DISPOSITION,
						"attachment; filename=\"" + baseFilename + ".json\""
				)
				.body(ApiResponse.ok("복약 이력을 내보냈습니다.", exportResponse));
	}
}
