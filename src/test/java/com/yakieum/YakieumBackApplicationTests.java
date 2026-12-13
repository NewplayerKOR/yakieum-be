package com.yakieum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.drug.client.MfdsDurProperties;
import com.yakieum.domain.drug.client.MfdsEasyDrugProperties;
import com.yakieum.domain.drug.client.MfdsPermitProperties;
import com.yakieum.global.error.ErrorCode;
import java.nio.file.Path;
import java.time.temporal.TemporalAccessor;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;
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
class YakieumBackApplicationTests {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private Environment environment;

	@Autowired
	private DateTimeProvider offsetDateTimeProvider;

	@Autowired
	private MfdsEasyDrugProperties mfdsEasyDrugProperties;

	@Autowired
	private MfdsPermitProperties mfdsPermitProperties;

	@Autowired
	private MfdsDurProperties mfdsDurProperties;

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
		assertThat(environment.getProperty("spring.datasource.url")).contains("jdbc:h2:mem:yakieum_test", "MODE=PostgreSQL");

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
				.andExpect(jsonPath("$.data.service").value("yakieum-back"))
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

	@Test
	@DisplayName("TASK-P07-DEV-03: Graceful Shutdown(20s), Redis 타임아웃(500ms/1000ms) 및 식약처 3종 API 타임아웃(2000ms/3500ms) 가드 설정이 반영된다")
	void gracefulShutdownAndExternalTimeoutGuardsAreConfigured() throws Exception {
		assertThat(environment.getProperty("server.shutdown")).isEqualTo("graceful");
		assertThat(environment.getProperty("spring.lifecycle.timeout-per-shutdown-phase")).isEqualTo("20s");
		assertThat(environment.getProperty("spring.data.redis.connect-timeout")).isEqualTo("500ms");
		assertThat(environment.getProperty("spring.data.redis.timeout")).isEqualTo("1000ms");

		assertThat(mfdsEasyDrugProperties.connectTimeoutMs()).isEqualTo(2000);
		assertThat(mfdsEasyDrugProperties.readTimeoutMs()).isEqualTo(3500);
		assertThat(mfdsPermitProperties.connectTimeoutMs()).isEqualTo(2000);
		assertThat(mfdsPermitProperties.readTimeoutMs()).isEqualTo(3500);
		assertThat(mfdsDurProperties.connectTimeoutMs()).isEqualTo(2000);
		assertThat(mfdsDurProperties.readTimeoutMs()).isEqualTo(3500);

		YamlPropertySourceLoader yamlLoader = new YamlPropertySourceLoader();
		List<PropertySource<?>> mainSources = yamlLoader.load(
				"mainApplicationYaml",
				new FileSystemResource(Path.of("src/main/resources/application.yaml"))
		);
		PropertySource<?> defaultSource = mainSources.getFirst();

		assertThat(defaultSource.getProperty("server.shutdown")).isEqualTo("graceful");
		assertThat(defaultSource.getProperty("spring.lifecycle.timeout-per-shutdown-phase")).isEqualTo("20s");
		assertThat(defaultSource.getProperty("spring.data.redis.connect-timeout")).isEqualTo("500ms");
		assertThat(defaultSource.getProperty("spring.data.redis.timeout")).isEqualTo("1000ms");
		assertThat(String.valueOf(defaultSource.getProperty("mfds.easy-drug.connect-timeout-ms"))).contains(":2000}");
		assertThat(String.valueOf(defaultSource.getProperty("mfds.easy-drug.read-timeout-ms"))).contains(":3500}");
		assertThat(String.valueOf(defaultSource.getProperty("mfds.permit.connect-timeout-ms"))).contains(":2000}");
		assertThat(String.valueOf(defaultSource.getProperty("mfds.permit.read-timeout-ms"))).contains(":3500}");
		assertThat(String.valueOf(defaultSource.getProperty("mfds.dur.connect-timeout-ms"))).contains(":2000}");
		assertThat(String.valueOf(defaultSource.getProperty("mfds.dur.read-timeout-ms"))).contains(":3500}");
	}

	@Test
	@DisplayName("TASK-P22-QA-01: prod 프로파일은 Neon Scale-to-Zero 보호를 위해 DB_POOL_MIN_IDLE=0, IDLE_TIMEOUT=30000, SCHEDULING_ENABLED=false, SYNC_ON_STARTUP=false를 기본값으로 강제한다")
	void prodProfileEnforcesServerlessScaleToZeroFailSafeDefaults() throws Exception {
		YamlPropertySourceLoader yamlLoader = new YamlPropertySourceLoader();
		List<PropertySource<?>> mainSources = yamlLoader.load(
				"mainApplicationYaml",
				new FileSystemResource(Path.of("src/main/resources/application.yaml"))
		);

		PropertySource<?> prodSource = mainSources.stream()
				.filter(source -> "prod".equals(source.getProperty("spring.config.activate.on-profile")))
				.findFirst()
				.orElseThrow(() -> new AssertionError("application.yaml에 prod 프로파일 섹션이 없습니다."));

		assertThat(String.valueOf(prodSource.getProperty("spring.datasource.hikari.minimum-idle"))).contains(":0}");
		assertThat(String.valueOf(prodSource.getProperty("spring.datasource.hikari.idle-timeout"))).contains(":30000}");
		assertThat(String.valueOf(prodSource.getProperty("yakieum.scheduling.enabled"))).contains(":false}");
		assertThat(String.valueOf(prodSource.getProperty("mfds.pill-identification.sync-on-startup")))
				.contains(":false}");
	}

}
