package com.phillog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.global.error.ErrorCode;
import java.time.temporal.TemporalAccessor;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Spring Boot 전체 컨텍스트 로드 및 공통 인프라(Health API, 전역 예외 처리, 프로파일 격리) 통합 QA 검증 테스트.
 */
@SpringBootTest
@ActiveProfiles("test")
class PhillLogBackApplicationTests {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private Environment environment;

	@Autowired
	private DateTimeProvider offsetDateTimeProvider;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(this.webApplicationContext).build();
	}

	@Test
	@DisplayName("test 프로파일에서 외부 컨테이너 없이 Spring 컨텍스트, Virtual Threads, JPA Auditing 빈이 정상 로드된다")
	void contextLoadsWithIsolatedTestEnvironment() {
		assertThat(environment.getActiveProfiles()).contains("test");
		assertThat(environment.getProperty("spring.threads.virtual.enabled", Boolean.class)).isTrue();
		assertThat(environment.getProperty("spring.datasource.url")).contains("jdbc:h2:mem:phillog_test", "MODE=PostgreSQL");

		Optional<TemporalAccessor> now = offsetDateTimeProvider.getNow();
		assertThat(now).isPresent();
	}

	@Test
	@DisplayName("전체 Spring WebApplicationContext에서 GET /api/health 호출 시 200 OK 및 표준 ApiResponse를 반환한다")
	void healthEndpointIntegrationCheck() throws Exception {
		mockMvc.perform(get("/api/health").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("OK"))
				.andExpect(jsonPath("$.data.status").value("UP"))
				.andExpect(jsonPath("$.data.service").value("phill-log-back"))
				.andExpect(jsonPath("$.timestamp").isNotEmpty());
	}

	@Test
	@DisplayName("전체 Spring WebApplicationContext에서 허용되지 않은 HTTP Method 요청 시 GlobalExceptionHandler가 405 응답을 반환한다")
	void methodNotAllowedIntegrationCheck() throws Exception {
		mockMvc.perform(post("/api/health").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_METHOD_NOT_ALLOWED.getCode()))
				.andExpect(jsonPath("$.message").value(ErrorCode.COMMON_METHOD_NOT_ALLOWED.getMessage()))
				.andExpect(jsonPath("$.timestamp").isNotEmpty());
	}

}
