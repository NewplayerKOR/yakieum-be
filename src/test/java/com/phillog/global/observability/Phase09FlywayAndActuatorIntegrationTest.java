package com.phillog.global.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.drug.client.MfdsPermitClient;
import com.phillog.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.phillog.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.phillog.domain.drug.service.DrugSyncOrchestrator;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * TASK-P09-QA-02: Flyway 마이그레이션 리소스, Actuator 보안 경계(내부망 전용) 및
 * HikariCP·식약처 OpenAPI·SWR Micrometer 메트릭 노출 통합 테스트.
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase09FlywayAndActuatorIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private MeterRegistry meterRegistry;

	@Autowired
	private DrugSyncOrchestrator drugSyncOrchestrator;

	@MockitoBean
	private MfdsPermitClient mfdsPermitClient;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	@DisplayName("Flyway V1 기준 스키마 및 V2 pg_trgm 마이그레이션 스크립트가 클래스패스에 존재한다")
	void flywayMigrationScriptsExistOnClasspath() {
		assertThat(new ClassPathResource("db/migration/V1__init.sql").exists()).isTrue();
		assertThat(new ClassPathResource("db/migration/V2__add_drug_caches_pg_trgm_index.sql").exists()).isTrue();
	}

	@Test
	@DisplayName("/actuator/health는 DB 헬스 상태를 UP으로 반환하며 프로브 경로도 접근 가능하다")
	void actuatorHealthEndpointReturnsUp() throws Exception {
		mockMvc.perform(get("/actuator/health").with(req -> {
					req.setRemoteAddr("203.0.113.10");
					return req;
				}))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.components.db.status").value("UP"));

		mockMvc.perform(get("/actuator/health/liveness").with(req -> {
					req.setRemoteAddr("203.0.113.10");
					return req;
				}))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	@Test
	@DisplayName("/actuator/metrics 및 /actuator/prometheus는 내부망(루프백·사설망)에서만 허용되고 외부 공인 IP는 차단된다")
	void actuatorMetricsAndPrometheusEnforceInternalNetworkBoundary() throws Exception {
		// 1. 루프백(127.0.0.1) -> 200 OK + HikariCP 및 SWR 게이지 메트릭 노출
		mockMvc.perform(get("/actuator/metrics/hikaricp.connections.active").with(req -> {
					req.setRemoteAddr("127.0.0.1");
					return req;
				}))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("hikaricp.connections.active"));

		mockMvc.perform(get("/actuator/metrics/phillog.drug.swr.permits.available").with(req -> {
					req.setRemoteAddr("10.0.1.25");
					return req;
				}))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("phillog.drug.swr.permits.available"));

		mockMvc.perform(get("/actuator/prometheus").with(req -> {
					req.setRemoteAddr("192.168.10.5");
					return req;
				}))
				.andExpect(status().isOk());

		// 2. 외부 공인 IP(203.0.113.10) -> 차단(401 Unauthorized: 익명 사용자 접근 거부)
		mockMvc.perform(get("/actuator/metrics").with(req -> {
					req.setRemoteAddr("203.0.113.10");
					return req;
				}))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/actuator/prometheus").with(req -> {
					req.setRemoteAddr("203.0.113.10");
					return req;
				}))
				.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("식약처 OpenAPI 호출 시 phillog.mfds.api.duration 타이머가 기록되어 /actuator/metrics로 관측된다")
	void mfdsApiLatencyTimerIsRecordedAndExposed() throws Exception {
		MfdsPermitListItem sample = new MfdsPermitListItem(
				"202106092", "타이레놀정500밀리그람", "한국얀센", "일반의약품", null, "정상", "아세트아미노펜", null, null
		);
		when(mfdsPermitClient.searchPermitList(anyString(), isNull(), anyInt(), anyInt()))
				.thenReturn(new MfdsPageResult<>(1, List.of(sample)));

		drugSyncOrchestrator.searchPermitList("타이레놀", 1, 10);

		Timer timer = meterRegistry.find("phillog.mfds.api.duration")
				.tag("api", "permit_list")
				.tag("outcome", "success")
				.timer();
		assertThat(timer).isNotNull();
		assertThat(timer.count()).isGreaterThanOrEqualTo(1L);

		mockMvc.perform(get("/actuator/metrics/phillog.mfds.api.duration").with(req -> {
					req.setRemoteAddr("127.0.0.1");
					return req;
				}))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("phillog.mfds.api.duration"));
	}
}
