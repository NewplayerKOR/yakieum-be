package com.phillog.domain.medication.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.medication.dto.DurCheckItemResponse;
import com.phillog.domain.medication.dto.DurConflictItemResponse;
import com.phillog.domain.medication.dto.MedicationCreateRequest;
import com.phillog.domain.medication.dto.MedicationDrugInfoResponse;
import com.phillog.domain.medication.dto.MedicationDurCheckRequest;
import com.phillog.domain.medication.dto.MedicationDurCheckResponse;
import com.phillog.domain.medication.dto.MedicationResponse;
import com.phillog.domain.medication.dto.MedicationUpdateRequest;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.service.MedicationService;
import com.phillog.global.config.SecurityConfig;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import com.phillog.global.error.GlobalExceptionHandler;
import com.phillog.global.security.JwtAccessDeniedHandler;
import com.phillog.global.security.JwtAuthenticationEntryPoint;
import com.phillog.global.security.JwtAuthenticationFilter;
import com.phillog.global.security.JwtTokenProvider;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * MedicationController 웹 슬라이스 테스트.
 */
@WebMvcTest(controllers = MedicationController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class MedicationControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private MedicationService medicationService;

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/medications 호출 시 201 Created와 확장된 drugInfo/warnings를 반환한다")
	void createMedicationReturns201() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		MedicationResponse response = new MedicationResponse(
				201L,
				12L,
				new MedicationDrugInfoResponse(
						101L,
						"202106092",
						"타이레놀정500밀리그람(아세트아미노펜)",
						"일반의약품",
						"https://nedrug.mfds.go.kr/itemImage/202106092"
				),
				"해열진통제 (타이레놀 500mg)",
				"해열·진통약",
				new BigDecimal("1.00"),
				DosageUnit.TABLET,
				new BigDecimal("30.00"),
				new BigDecimal("30.00"),
				false,
				"열이 38도 이상일 때 식후 복용",
				true,
				List.of(new DrugWarningResponse(
						"AGE_CAUTION",
						"WARNING",
						"DUR",
						"SENIOR",
						"고령자(만 65세 이상) 복용 시 주의사항이 포함된 의약품입니다. 복용 전 담당 의사 또는 약사와 반드시 상담하세요.",
						null,
						null,
						null
				))
		);

		when(medicationService.createMedication(eq(1L), eq(12L), any(MedicationCreateRequest.class)))
				.thenReturn(response);

		String requestBody = """
				{
				  "itemSeq": "202106092",
				  "displayName": "해열진통제 (타이레놀 500mg)",
				  "groupName": "해열·진통약",
				  "dosageAmount": 1.0,
				  "dosageUnit": "TABLET",
				  "totalQuantity": 30.0,
				  "remainingQuantity": 30.0,
				  "instructionsMemo": "열이 38도 이상일 때 식후 복용"
				}
				""";

		mockMvc.perform(post("/api/v1/profiles/12/medications")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.medicationId").value(201))
				.andExpect(jsonPath("$.data.groupName").value("해열·진통약"))
				.andExpect(jsonPath("$.data.drugInfo.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.drugInfo.etcOtcName").value("일반의약품"))
				.andExpect(jsonPath("$.data.lowStockWarning").value(false))
				.andExpect(jsonPath("$.data.warnings[0].type").value("AGE_CAUTION"))
				.andExpect(jsonPath("$.data.warnings[0].severity").value("WARNING"));
	}

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/medications/dur-check 호출 시 200 OK와 교차 충돌 및 상담 안내를 반환한다")
	void checkDurSafetyReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		MedicationDurCheckResponse durResponse = new MedicationDurCheckResponse(
				12L,
				2,
				3,
				true,
				true,
				"금기·주의가 감지된 의약품은 임의로 복용하거나 중단하지 말고, 처방·복용 전 반드시 담당 의사 또는 약사와 상담하세요.",
				List.of(new DurConflictItemResponse(
						"CONCOMITANT_CONTRAINDICATION",
						"DANGER",
						"200001234",
						"리피토정10밀리그램",
						205L,
						"201900123",
						"스포라녹스캡슐",
						true,
						"[리피토정10밀리그램]과 기존 복용 약물 [스포라녹스캡슐]은 병용금기입니다: 횡문근융해증 위험. 복용 전 담당 의사 또는 약사와 반드시 상담하세요."
				)),
				List.of(new DurCheckItemResponse(
						"200001234",
						"리피토정10밀리그램",
						"전문의약품",
						List.of(new DrugWarningResponse(
								"CONCOMITANT_CONTRAINDICATION",
								"DANGER",
								"DUR",
								"201900123",
								"현재 복용 중인 [스포라녹스캡슐]과 병용금기입니다: 횡문근융해증 위험. 복용 전 담당 의사 또는 약사와 반드시 상담하세요.",
								205L,
								"201900123",
								"스포라녹스캡슐"
						))
				))
		);

		when(medicationService.checkDurSafety(eq(1L), eq(12L), any(MedicationDurCheckRequest.class)))
				.thenReturn(durResponse);

		String requestBody = """
				{
				  "itemSeqs": ["200001234", "202106092"],
				  "includeActiveMedications": true
				}
				""";

		mockMvc.perform(post("/api/v1/profiles/12/medications/dur-check")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("DUR 사전 안전 점검이 완료되었습니다."))
				.andExpect(jsonPath("$.data.profileId").value(12))
				.andExpect(jsonPath("$.data.checkedCount").value(2))
				.andExpect(jsonPath("$.data.activeMedicationCount").value(3))
				.andExpect(jsonPath("$.data.hasDangerWarning").value(true))
				.andExpect(jsonPath("$.data.conflicts[0].existingMedication").value(true))
				.andExpect(jsonPath("$.data.items[0].etcOtcName").value("전문의약품"));
	}

	@Test
	@DisplayName("POST .../dur-check 호출 시 itemSeqs가 비었거나 20건 초과이면 400, 미존재 약품이면 404를 반환한다")
	void checkDurSafetyValidationAndNotFoundErrors() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");

		// 1. 빈 itemSeqs -> 400
		mockMvc.perform(post("/api/v1/profiles/12/medications/dur-check")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"itemSeqs": []}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 2. 21건 초과 -> 400
		String overLimitSeqs = IntStream.rangeClosed(1, 21)
				.mapToObj(i -> "\"ITEM" + i + "\"")
				.collect(java.util.stream.Collectors.joining(","));
		mockMvc.perform(post("/api/v1/profiles/12/medications/dur-check")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"itemSeqs\": [" + overLimitSeqs + "]}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 3. 미존재 품목코드 -> 404 DRUG_NOT_FOUND
		when(medicationService.checkDurSafety(eq(1L), eq(12L), any(MedicationDurCheckRequest.class)))
				.thenThrow(new BusinessException(ErrorCode.DRUG_NOT_FOUND));
		mockMvc.perform(post("/api/v1/profiles/12/medications/dur-check")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"itemSeqs": ["UNKNOWN999"]}
								"""))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("DRUG_NOT_FOUND"));
	}

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/medications 호출 시 필수값이 누락되면 400 Bad Request를 반환한다")
	void createMedicationWithInvalidInputReturns400() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");

		String invalidBody = """
				{
				  "displayName": "",
				  "dosageAmount": 0,
				  "dosageUnit": "TABLET"
				}
				""";

		mockMvc.perform(post("/api/v1/profiles/12/medications")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(invalidBody))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}

	@Test
	@DisplayName("GET /api/v1/profiles/{profileId}/medications 호출 시 약물 목록을 반환한다")
	void getMedicationsReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		MedicationResponse item = new MedicationResponse(
				201L,
				12L,
				null,
				"오메가3",
				null,
				new BigDecimal("2.00"),
				DosageUnit.CAPSULE,
				new BigDecimal("60.00"),
				new BigDecimal("4.00"),
				true,
				null,
				true,
				List.of()
		);

		when(medicationService.getMedications(1L, 12L, true, null)).thenReturn(List.of(item));

		mockMvc.perform(get("/api/v1/profiles/12/medications")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("activeOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data[0].medicationId").value(201))
				.andExpect(jsonPath("$.data[0].lowStockWarning").value(true));
	}

	@Test
	@DisplayName("GET .../medications?groupName= 및 GET .../medications/groups 엔드포인트가 정상 동작한다")
	void getMedicationsWithGroupFilterAndGroupsListReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		MedicationResponse filteredItem = new MedicationResponse(
				202L,
				12L,
				null,
				"코싹정",
				"비염약",
				new BigDecimal("1.00"),
				DosageUnit.TABLET,
				null,
				null,
				false,
				null,
				true,
				List.of()
		);

		when(medicationService.getMedications(1L, 12L, true, "비염약")).thenReturn(List.of(filteredItem));
		when(medicationService.getMedicationGroups(1L, 12L, true))
				.thenReturn(List.of("고혈압약", "비염약", "해열·진통약"));

		mockMvc.perform(get("/api/v1/profiles/12/medications")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("activeOnly", "true")
						.param("groupName", "비염약"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].medicationId").value(202))
				.andExpect(jsonPath("$.data[0].groupName").value("비염약"));

		mockMvc.perform(get("/api/v1/profiles/12/medications/groups")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data[0]").value("고혈압약"))
				.andExpect(jsonPath("$.data[1]").value("비염약"))
				.andExpect(jsonPath("$.data[2]").value("해열·진통약"));
	}

	@Test
	@DisplayName("PATCH 및 DELETE /api/v1/profiles/{profileId}/medications/{medicationId} 호출 시 정상 응답을 반환한다")
	void updateAndDeactivateMedicationReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		MedicationResponse updated = new MedicationResponse(
				201L,
				12L,
				null,
				"오메가3 프리미엄",
				null,
				new BigDecimal("2.00"),
				DosageUnit.CAPSULE,
				new BigDecimal("60.00"),
				new BigDecimal("30.00"),
				false,
				"식후 복용",
				true,
				List.of()
		);

		when(medicationService.updateMedication(eq(1L), eq(12L), eq(201L), any(MedicationUpdateRequest.class)))
				.thenReturn(updated);
		doNothing().when(medicationService).deactivateMedication(1L, 12L, 201L);

		String patchBody = """
				{
				  "displayName": "오메가3 프리미엄",
				  "groupName": "",
				  "remainingQuantity": 30.0
				}
				""";

		mockMvc.perform(patch("/api/v1/profiles/12/medications/201")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(patchBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.displayName").value("오메가3 프리미엄"))
				.andExpect(jsonPath("$.data.groupName").isEmpty())
				.andExpect(jsonPath("$.data.lowStockWarning").value(false));

		mockMvc.perform(delete("/api/v1/profiles/12/medications/201")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		// groupName 50자 초과 시 400 COMMON_INVALID_INPUT 검증
		String overLengthGroup = "가".repeat(51);
		mockMvc.perform(patch("/api/v1/profiles/12/medications/201")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"groupName\": \"" + overLengthGroup + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}
}
