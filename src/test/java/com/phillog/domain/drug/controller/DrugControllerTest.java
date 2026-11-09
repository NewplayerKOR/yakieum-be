package com.phillog.domain.drug.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.drug.dto.DrugDetailResponse;
import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.service.DrugService;
import com.phillog.global.common.PageResponse;
import com.phillog.global.config.SecurityConfig;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import com.phillog.global.error.GlobalExceptionHandler;
import com.phillog.global.security.JwtAccessDeniedHandler;
import com.phillog.global.security.JwtAuthenticationEntryPoint;
import com.phillog.global.security.JwtAuthenticationFilter;
import com.phillog.global.security.JwtTokenProvider;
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
	@DisplayName("GET /api/v1/drugs/search 호출 시 페이지네이션된 의약품 검색 목록을 반환한다")
	void searchDrugsReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		PageResponse<DrugSearchItemResponse> pageResponse = new PageResponse<>(
				List.of(new DrugSearchItemResponse(
						101L,
						"202106092",
						"타이레놀정500밀리그람(아세트아미노펜)",
						"(주)한국얀센",
						"감기로 인한 발열 및 통증, 두통",
						"https://nedrug.mfds.go.kr/itemImage/202106092"
				)),
				0,
				10,
				1L,
				1,
				false
		);

		when(drugService.searchDrugs("타이레놀", 0, 10)).thenReturn(pageResponse);

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "타이레놀")
						.param("page", "0")
						.param("size", "10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.content[0].drugCacheId").value(101))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.totalElements").value(1));
	}

	@Test
	@DisplayName("GET /api/v1/drugs/{itemSeq} 호출 시 의약품 상세 정보와 맞춤형 warnings 배열을 반환한다")
	void getDrugDetailReturns200WithWarnings() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		DrugDetailResponse detailResponse = new DrugDetailResponse(
				101L,
				"202106092",
				"타이레놀정500밀리그람(아세트아미노펜)",
				"(주)한국얀센",
				"감기로 인한 발열 및 통증",
				"1회 1~2정",
				"음주자 주의",
				"고령자 주의",
				"알코올 병용 주의",
				"발진",
				"실온 보관",
				"https://nedrug.mfds.go.kr/itemImage/202106092",
				List.of(new DrugWarningResponse(
						"AGE_CAUTION",
						"SENIOR",
						"고령자(만 65세 이상) 복용 시 주의사항이 포함된 의약품입니다."
				)),
				OffsetDateTime.parse("2026-11-09T08:00:00+09:00")
		);

		when(drugService.getDrugDetail(1L, "202106092", 12L)).thenReturn(detailResponse);

		mockMvc.perform(get("/api/v1/drugs/202106092")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("profileId", "12"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.warnings[0].type").value("AGE_CAUTION"))
				.andExpect(jsonPath("$.data.warnings[0].target").value("SENIOR"));
	}

	@Test
	@DisplayName("식약처 외부 OpenAPI 연동 장애 시 502 Bad Gateway(DRUG_EXTERNAL_API_ERROR)를 반환한다")
	void searchDrugsReturns502WhenExternalApiFails() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		when(drugService.searchDrugs("타이레놀", 0, 10))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "타이레놀"))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("DRUG_EXTERNAL_API_ERROR"));
	}
}
