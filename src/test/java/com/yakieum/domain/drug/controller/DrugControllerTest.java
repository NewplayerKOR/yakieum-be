package com.yakieum.domain.drug.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.drug.dto.DrugDetailResponse;
import com.yakieum.domain.drug.dto.DrugDurSummaryResponse;
import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.domain.drug.dto.DrugWarningResponse;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.service.DrugSafetyWarningEvaluator;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.error.GlobalExceptionHandler;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtTokenProvider;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * DrugController 웹 슬라이스 테스트.
 */
@WebMvcTest(controllers = DrugController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class DrugControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private DrugService drugService;

	@Test
	@DisplayName("GET /api/v1/drugs/search 호출 시 기본 필터(ALL, includeCanceled=false)와 하이브리드 필드가 포함된 검색 목록을 반환한다")
	void searchDrugsReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		PageResponse<DrugSearchItemResponse> pageResponse = new PageResponse<>(
				List.of(new DrugSearchItemResponse(
						101L,
						"202106092",
						"타이레놀정500밀리그람(아세트아미노펜)",
						"(주)한국얀센",
						"일반의약품",
						"아세트아미노펜",
						"흰색의 장방형 정제",
						"감기로 인한 발열 및 통증, 두통",
						"https://nedrug.mfds.go.kr/itemImage/202106092",
						DrugDataSource.HYBRID
				)),
				0,
				10,
				1L,
				1,
				false
		);

		when(drugService.searchDrugs("타이레놀", "ALL", false, 0, 10)).thenReturn(pageResponse);

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "타이레놀")
						.param("page", "0")
						.param("size", "10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.content[0].drugCacheId").value(101))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.content[0].etcOtcName").value("일반의약품"))
				.andExpect(jsonPath("$.data.content[0].mainIngredient").value("아세트아미노펜"))
				.andExpect(jsonPath("$.data.content[0].chart").value("흰색의 장방형 정제"))
				.andExpect(jsonPath("$.data.content[0].dataSource").value("HYBRID"))
				.andExpect(jsonPath("$.data.totalElements").value(1));
	}

	@Test
	@DisplayName("GET /api/v1/drugs/search 호출 시 etcOtc 및 includeCanceled 쿼리 파라미터가 정확히 전달된다")
	void searchDrugsWithFiltersReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		PageResponse<DrugSearchItemResponse> pageResponse = new PageResponse<>(
				List.of(new DrugSearchItemResponse(
						null,
						"200001234",
						"리피토정10밀리그램(아토르바스타틴칼슘삼수화물)",
						"한국화이자제약(주)",
						"전문의약품",
						"아토르바스타틴칼슘삼수화물",
						null,
						null,
						"https://nedrug.mfds.go.kr/itemImage/200001234",
						DrugDataSource.PERMIT_INFO
				)),
				1,
				20,
				1L,
				1,
				false
		);

		when(drugService.searchDrugs("리피토", "ETC", true, 1, 20)).thenReturn(pageResponse);

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "리피토")
						.param("etcOtc", "ETC")
						.param("includeCanceled", "true")
						.param("page", "1")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content[0].etcOtcName").value("전문의약품"))
				.andExpect(jsonPath("$.data.content[0].dataSource").value("PERMIT_INFO"));
	}

	@Test
	@DisplayName("GET /api/v1/drugs/search 호출 시 잘못된 etcOtc 필터가 전달되면 400 Bad Request를 반환한다")
	void searchDrugsWithInvalidEtcOtcReturns400() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		when(drugService.searchDrugs("타이레놀", "INVALID", false, 0, 10))
				.thenThrow(new BusinessException(
						ErrorCode.COMMON_INVALID_INPUT,
						"의약품 구분 필터(etcOtc)는 ALL, ETC, OTC 중 하나여야 합니다."
				));

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "타이레놀")
						.param("etcOtc", "INVALID"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));
	}

	@Test
	@DisplayName("GET /api/v1/drugs/{itemSeq} 호출 시 의약품 상세·DUR 요약·상담 안내·맞춤형 warnings를 반환한다")
	void getDrugDetailReturns200WithWarnings() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		DrugDetailResponse detailResponse = new DrugDetailResponse(
				102L,
				"200001234",
				"리피토정10밀리그램",
				"한국화이자제약(주)",
				"전문의약품",
				"아토르바스타틴칼슘삼수화물",
				"흰색의 타원형 정제",
				"정상",
				DrugDataSource.PERMIT_INFO,
				"심장혈관 질환 위험성 감소",
				"1일 1회 10mg",
				"임부 및 수유부 금기",
				"고령자 주의",
				"이트라코나졸과 병용 금기",
				"근육병증",
				"실온 보관",
				"임의로 중단하지 마세요.",
				"https://nedrug.mfds.go.kr/itemImage/200001234",
				new DrugDurSummaryResponse(false, true, true, false, false, false, "고지혈증치료제", "고령자 주의", "1등급"),
				DrugSafetyWarningEvaluator.DEFAULT_CONSULTATION_NOTICE,
				List.of(new DrugWarningResponse(
						"AGE_CAUTION",
						"WARNING",
						"DUR",
						"SENIOR",
						"고령자(만 65세 이상) 노인주의 DUR 의약품입니다. 복용 전 담당 의사 또는 약사와 반드시 상담하세요.",
						null,
						null,
						null
				)),
				OffsetDateTime.parse("2026-11-13T21:30:00+09:00")
		);

		when(drugService.getDrugDetail(1L, "200001234", 12L)).thenReturn(detailResponse);

		mockMvc.perform(get("/api/v1/drugs/200001234")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("profileId", "12"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.itemSeq").value("200001234"))
				.andExpect(jsonPath("$.data.etcOtcName").value("전문의약품"))
				.andExpect(jsonPath("$.data.dataSource").value("PERMIT_INFO"))
				.andExpect(jsonPath("$.data.durSummary.hasElderlyCaution").value(true))
				.andExpect(jsonPath("$.data.consultationNotice").value(DrugSafetyWarningEvaluator.DEFAULT_CONSULTATION_NOTICE))
				.andExpect(jsonPath("$.data.warnings[0].type").value("AGE_CAUTION"))
				.andExpect(jsonPath("$.data.warnings[0].severity").value("WARNING"))
				.andExpect(jsonPath("$.data.warnings[0].source").value("DUR"))
				.andExpect(jsonPath("$.data.warnings[0].target").value("SENIOR"));
	}

	@Test
	@DisplayName("식약처 외부 OpenAPI 연동 장애 시 502 Bad Gateway(DRUG_EXTERNAL_API_ERROR)를 반환한다")
	void searchDrugsReturns502WhenExternalApiFails() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		when(drugService.searchDrugs("타이레놀", "ALL", false, 0, 10))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "타이레놀"))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("DRUG_EXTERNAL_API_ERROR"));
	}
}
