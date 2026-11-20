package com.phillog.domain.medication.client;

import com.phillog.domain.medication.dto.OcrExtractedMedication;
import com.phillog.domain.medication.dto.OcrExtractionResult;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gemini / OpenAI 등 Vision LLM 기반 처방전·약봉투 OCR 공용 프롬프트 및 JSON 응답 파서.
 */
final class VisionOcrPromptSupport {

	static final String PRESCRIPTION_OCR_PROMPT = """
			당신은 한국 처방전·약봉투 OCR 분석 전문가입니다.
			첨부된 이미지에서 복용 약품 목록을 추출해 반드시 아래 JSON 객체 형식만 반환하세요(마크다운 설명 금지).
			{
			  "items": [
			    {
			      "rawMedicationName": "약품명(예: 타이레놀정 500mg)",
			      "dosageAmount": 1.0,
			      "dosageUnit": "TABLET",
			      "dailyDoseCount": 3,
			      "durationDays": 3,
			      "suggestedTimeSlots": ["MORNING", "LUNCH", "DINNER"],
			      "confidence": 0.92
			    }
			  ]
			}
			규칙:
			- dosageUnit은 TABLET, CAPSULE, PACKET, ML, DROP, PUFF, PATCH, APPLY, GRAM, OTHER 중 하나를 사용하세요.
			- suggestedTimeSlots는 MORNING, LUNCH, DINNER, BEDTIME 중 해당하는 값만 배열로 넣으세요.
			- 이미지에서 약품을 찾지 못하면 {"items": []}를 반환하세요.
			- 확인되지 않는 숫자 필드는 null로 반환하세요.
			""";

	private VisionOcrPromptSupport() {
	}

	/**
	 * Vision LLM이 반환한 JSON 문자열(선택적 마크다운 코드펜스 포함)을 OcrExtractionResult로 변환한다.
	 */
	static OcrExtractionResult parseStructuredResult(
			JsonMapper jsonMapper,
			String providerLabel,
			String rawContent
	) {
		if (rawContent == null || rawContent.isBlank()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		String cleanedJson = stripMarkdownCodeFence(rawContent);
		try {
			JsonNode root = jsonMapper.readTree(cleanedJson);
			if (root == null || !root.isObject()) {
				throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
			}
			JsonNode itemsNode = root.path("items");
			if (!itemsNode.isArray()) {
				throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
			}
			List<OcrExtractedMedication> items = new ArrayList<>(itemsNode.size());
			for (JsonNode itemNode : itemsNode) {
				if (itemNode == null || !itemNode.isObject()) {
					continue;
				}
				String rawName = textOrNull(itemNode.get("rawMedicationName"));
				if (rawName == null) {
					continue;
				}
				items.add(new OcrExtractedMedication(
						rawName,
						decimalOrNull(itemNode.get("dosageAmount")),
						parseDosageUnit(textOrNull(itemNode.get("dosageUnit"))),
						intOrNull(itemNode.get("dailyDoseCount")),
						intOrNull(itemNode.get("durationDays")),
						parseTimeSlots(itemNode.get("suggestedTimeSlots")),
						doubleOrNull(itemNode.get("confidence"))
				));
			}
			return new OcrExtractionResult(providerLabel, List.copyOf(items));
		} catch (BusinessException ex) {
			throw ex;
		} catch (JacksonException ex) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
	}

	static String stripMarkdownCodeFence(String raw) {
		String trimmed = raw.trim();
		if (trimmed.startsWith("```")) {
			int firstNewline = trimmed.indexOf('\n');
			if (firstNewline > 0) {
				trimmed = trimmed.substring(firstNewline + 1);
			}
			if (trimmed.endsWith("```")) {
				trimmed = trimmed.substring(0, trimmed.length() - 3);
			}
		}
		return trimmed.trim();
	}

	private static String textOrNull(JsonNode node) {
		if (node == null || node.isNull() || node.isMissingNode()) {
			return null;
		}
		String text = node.asString("").trim();
		return text.isEmpty() ? null : text;
	}

	private static BigDecimal decimalOrNull(JsonNode node) {
		if (node == null || node.isNull() || node.isMissingNode()) {
			return null;
		}
		if (node.isNumber()) {
			return node.decimalValue();
		}
		String text = node.asString("").trim();
		if (text.isEmpty()) {
			return null;
		}
		try {
			return new BigDecimal(text);
		} catch (NumberFormatException ignored) {
			return null;
		}
	}

	private static Integer intOrNull(JsonNode node) {
		if (node == null || node.isNull() || node.isMissingNode()) {
			return null;
		}
		if (node.isNumber()) {
			return node.asInt();
		}
		String text = node.asString("").trim();
		if (text.isEmpty()) {
			return null;
		}
		try {
			return Integer.parseInt(text);
		} catch (NumberFormatException ignored) {
			return null;
		}
	}

	private static Double doubleOrNull(JsonNode node) {
		if (node == null || node.isNull() || node.isMissingNode()) {
			return null;
		}
		if (node.isNumber()) {
			return node.asDouble();
		}
		String text = node.asString("").trim();
		if (text.isEmpty()) {
			return null;
		}
		try {
			return Double.parseDouble(text);
		} catch (NumberFormatException ignored) {
			return null;
		}
	}

	private static DosageUnit parseDosageUnit(String rawUnit) {
		if (rawUnit == null || rawUnit.isBlank()) {
			return DosageUnit.TABLET;
		}
		try {
			return DosageUnit.valueOf(rawUnit.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException ignored) {
			return DosageUnit.OTHER;
		}
	}

	private static List<TimeSlot> parseTimeSlots(JsonNode slotsNode) {
		if (slotsNode == null || !slotsNode.isArray()) {
			return List.of();
		}
		List<TimeSlot> result = new ArrayList<>(slotsNode.size());
		for (JsonNode element : slotsNode) {
			String raw = textOrNull(element);
			if (raw == null) {
				continue;
			}
			try {
				TimeSlot slot = TimeSlot.valueOf(raw.toUpperCase(Locale.ROOT));
				if (!result.contains(slot)) {
					result.add(slot);
				}
			} catch (IllegalArgumentException ignored) {
				// 알 수 없는 슬롯은 무시
			}
		}
		return List.copyOf(result);
	}
}
