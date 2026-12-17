package com.yakieum.global.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.drug.client.MfdsPermitClient;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.service.DrugSyncOrchestrator;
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
 * TASK-P09-QA-02 관측성 및 마이그레이션 통합 테스트 클래스이다.
 * Flyway 마이그레이션 리소스 존재 여부, Actuator 헬스 프로브 공개 범위, 내부망 CIDR 전용 메트릭·Prometheus 보안 경계,
 * 그리고 HikariCP·식약처 OpenAPI·SWR Micrometer 메트릭 노출을 검증한다.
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

	// 외부 식약처 네트워크 호출을 격리하고 DrugSyncOrchestrator의 Micrometer 타이머 기록 경로만 결정적으로 검증한다.
	@MockitoBean
	private MfdsPermitClient mfdsPermitClient;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	/**
	 * 운영 DB 초기 스키마(V1)와 의약품 pg_trgm 인덱스(V2) 마이그레이션 파일이 패키징 리소스에 포함되는지 확인한다.
	 */
	@Test
	@DisplayName("Flyway V1 기준 스키마 및 V2 pg_trgm 마이그레이션 스크립트가 클래스패스에 존재한다")
	void flywayMigrationScriptsExistOnClasspath() {
		assertThat(new ClassPathResource("db/migration/V1__init.sql").exists()).isTrue();
		assertThat(new ClassPathResource("db/migration/V2__add_drug_caches_pg_trgm_index.sql").exists()).isTrue();
	}

	/**
	 * 외부 공인 IP에서 들어오는 컨테이너 프로브 요청에서도 /actuator/health와 liveness가 UP을 반환하는지 검증한다.
	 */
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

	/**
	 * 루프백·사설망 CIDR에서는 HikariCP·SWR·Prometheus 메트릭을 허용하되 외부 공인 IP 요청은 401로 차단해
	 * 내부 운영 지표 유출을 방지하는 보안 경계를 검증한다.
	 */
	@Test
	@DisplayName("/actuator/metrics 및 /actuator/prometheus는 내부망(루프백·사설망)에서만 허용되고 외부 공인 IP는 차단된다")
	void actuatorMetricsAndPrometheusEnforceInternalNetworkBoundary() throws Exception {
		// 1단계: 루프백(127.0.0.1)과 사설망(10.x, 192.168.x)에서 HikariCP·SWR·Prometheus 메트릭 조회가 허용되는지 확인한다.
		mockMvc.perform(get("/actuator/metrics/hikaricp.connections.active").with(req -> {
					req.setRemoteAddr("127.0.0.1");
					return req;
				}))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("hikaricp.connections.active"));

		mockMvc.perform(get("/actuator/metrics/yakieum.drug.swr.permits.available").with(req -> {
					req.setRemoteAddr("10.0.1.25");
					return req;
				}))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("yakieum.drug.swr.permits.available"));

		mockMvc.perform(get("/actuator/prometheus").with(req -> {
					req.setRemoteAddr("192.168.10.5");
					return req;
				}))
				.andExpect(status().isOk());

		// 2단계: 허용 CIDR 밖의 외부 공인 IP(203.0.113.10) 요청은 401 Unauthorized로 차단한다.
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

	/**
	 * 식약처 허가목록 조회 시 yakieum.mfds.api.duration 타이머가 api·outcome 태그와 함께 기록되어
	 * Actuator 메트릭으로 관측되는지 검증한다.
	 */
	@Test
	@DisplayName("식약처 OpenAPI 호출 시 yakieum.mfds.api.duration 타이머가 기록되어 /actuator/metrics로 관측된다")
	void mfdsApiLatencyTimerIsRecordedAndExposed() throws Exception {
		MfdsPermitListItem sample = new MfdsPermitListItem(
				"202106092", "타이레놀정500밀리그람", "한국얀센", "일반의약품", null, "정상", "아세트아미노펜", null, null
		);
		when(mfdsPermitClient.searchPermitList(anyString(), isNull(), anyInt(), anyInt()))
				.thenReturn(new MfdsPageResult<>(1, List.of(sample)));

		drugSyncOrchestrator.searchPermitList("타이레놀", 1, 10);

		Timer timer = meterRegistry.find("yakieum.mfds.api.duration")
				.tag("api", "permit_list")
				.tag("outcome", "success")
				.timer();
		assertThat(timer).isNotNull();
		assertThat(timer.count()).isGreaterThanOrEqualTo(1L);

		mockMvc.perform(get("/actuator/metrics/yakieum.mfds.api.duration").with(req -> {
					req.setRemoteAddr("127.0.0.1");
					return req;
				}))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("yakieum.mfds.api.duration"));
	}
}
