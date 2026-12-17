package com.yakieum.domain.intake.controller;

import com.yakieum.domain.intake.dto.IntakeExportResponse;
import com.yakieum.domain.intake.service.IntakeExportService;
import com.yakieum.domain.intake.service.IntakeExportService.ExportFormat;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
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
 * 복약 이력 CSV/JSON 백업 내보내기 엔드포인트를 제공하는 컨트롤러이다 (SRS.md 5.13절 F12, API_SPEC.md 13.3절).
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
	 * VIEWER 이상 권한으로 지정 기간(최대 366일)의 정기·PRN 복약 이력을 CSV 또는 JSON 형식으로 내보낸다
	 * ({@code GET /api/v1/profiles/{profileId}/intake-logs/export}).
	 *
	 * <p>{@code format=csv}(기본값)이면 {@code text/csv;charset=UTF-8} 원시 바이트({@code bom=true} 기본값으로
	 * Excel 한글 호환 UTF-8 BOM 포함)를 반환하고, {@code format=json}이면 {@link ApiResponse} 래핑 JSON을 반환한다.
	 * 두 포맷 모두 {@code Content-Disposition: attachment} 헤더에 {@code yakieum-intake-{profileId}-{startDate}_{endDate}.{ext}} 파일명을 설정한다.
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
		String baseFilename = "yakieum-intake-" + profileId + "-" + startDate + "_" + endDate;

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
