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
import com.phillog.domain.medication.dto.MedicationCreateRequest;
import com.phillog.domain.medication.dto.MedicationDrugInfoResponse;
import com.phillog.domain.medication.dto.MedicationResponse;
import com.phillog.domain.medication.dto.MedicationUpdateRequest;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.service.MedicationService;
import com.phillog.global.config.SecurityConfig;
import com.phillog.global.error.GlobalExceptionHandler;
import com.phillog.global.security.JwtAccessDeniedHandler;
import com.phillog.global.security.JwtAuthenticationEntryPoint;
import com.phillog.global.security.JwtAuthenticationFilter;
import com.phillog.global.security.JwtTokenProvider;
import java.math.BigDecimal;
import java.util.List;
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
	@DisplayName("POST /api/v1/profiles/{profileId}/medications 호출 시 201 Created와 등록된 약물 정보를 반환한다")
	void createMedicationReturns201() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		MedicationResponse response = new MedicationResponse(
				201L,
				12L,
				new MedicationDrugInfoResponse(
						101L,
						"202106092",
						"타이레놀정500밀리그람(아세트아미노펜)",
						"https://nedrug.mfds.go.kr/itemImage/202106092"
				),
				"해열진통제 (타이레놀 500mg)",
				new BigDecimal("1.00"),
				DosageUnit.TABLET,
				new BigDecimal("30.00"),
				new BigDecimal("30.00"),
				false,
				"열이 38도 이상일 때 식후 복용",
				true,
				List.of(new DrugWarningResponse(
						"AGE_CAUTION",
						"SENIOR",
						"고령자(만 65세 이상) 복용 시 주의사항이 포함된 의약품입니다."
				))
		);

		when(medicationService.createMedication(eq(1L), eq(12L), any(MedicationCreateRequest.class)))
				.thenReturn(response);

		String requestBody = """
				{
				  "itemSeq": "202106092",
				  "displayName": "해열진통제 (타이레놀 500mg)",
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
				.andExpect(jsonPath("$.data.drugInfo.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.lowStockWarning").value(false))
				.andExpect(jsonPath("$.data.warnings[0].type").value("AGE_CAUTION"));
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
				new BigDecimal("2.00"),
				DosageUnit.CAPSULE,
				new BigDecimal("60.00"),
				new BigDecimal("4.00"),
				true,
				null,
				true,
				List.of()
		);

		when(medicationService.getMedications(1L, 12L, true)).thenReturn(List.of(item));

		mockMvc.perform(get("/api/v1/profiles/12/medications")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("activeOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data[0].medicationId").value(201))
				.andExpect(jsonPath("$.data[0].lowStockWarning").value(true));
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
				  "remainingQuantity": 30.0
				}
				""";

		mockMvc.perform(patch("/api/v1/profiles/12/medications/201")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(patchBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.displayName").value("오메가3 프리미엄"))
				.andExpect(jsonPath("$.data.lowStockWarning").value(false));

		mockMvc.perform(delete("/api/v1/profiles/12/medications/201")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));
	}
}
