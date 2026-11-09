package com.phillog.global.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.global.error.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * HealthController 단위 테스트.
 */
class HealthControllerTest {

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		HealthController healthController = new HealthController("phill-log-back");
		this.mockMvc = MockMvcBuilders.standaloneSetup(healthController)
				.setControllerAdvice(new GlobalExceptionHandler())
				.build();
	}

	@Test
	@DisplayName("GET /api/health 호출 시 200 OK와 UP 상태를 포함한 표준 ApiResponse를 반환한다")
	void healthCheckReturnsUpStatus() throws Exception {
		mockMvc.perform(get("/api/health").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("OK"))
				.andExpect(jsonPath("$.data.status").value("UP"))
				.andExpect(jsonPath("$.data.service").value("phill-log-back"))
				.andExpect(jsonPath("$.timestamp").exists());
	}
}
