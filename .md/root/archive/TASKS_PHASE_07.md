# TASKS_PHASE_07.md - Phase 07 Completed Tasks Archive

- **Phase**: 07 (오프라인·서버 장애 가용성 및 식약처 외부 OpenAPI 3단계 선택적 조회·병렬화)
- **관련 문서**: [TASKS.md](../TASKS.md) | [FEATURES.md](../FEATURES.md) | [SRS.md](../../docs/SRS.md) | [API_SPEC.md](../../docs/API_SPEC.md)

---

- [x] `TASK-P07-PM-01` Phase 07 오프라인·서버 장애 가용성(`Option 2-A + 2-B`) 및 식약처 외부 OpenAPI 3단계 선택적 조회·병렬화(`Option 3-A`) 기획, `SRS`/`API_SPEC` v1.3.0 개정, WBS 할당 및 프론트 문서 동기화
  - 완료일: 2026-11-15
  - 담당: PM | 우선순위: P1 | Phase: 07 | 선행 조건: `TASK-P06-PM-02`
  - 목표: 네트워크 단절(오프라인)·서버 업데이트/일시 멈춤 시 앱 가용성 확보 및 오프라인 복약 체크 임시 큐잉(`Option 2-A + 2-B`), 식약처 외부 OpenAPI 로딩 속도 개선 및 필요한 데이터만 선택적으로 조회하는 3단계 조회 아키텍처(`Option 3-A`)를 설계하고, `SRS.md`·`API_SPEC.md` v1.3.0 개정, `front/.md/docs/*` 4종 동기화 및 Phase 07 WBS(`DEV-01~03`, `QA-01`, `PM-02`) 할당을 완료한다.
  - 완료 기준 (DoD):
    - `SRS.md` v1.3.0(5.6절 3단계 선택적 조회·DUR 8종 완전 병렬화·`numOfRows` 차등 경량화·`JdkClientHttpRequestFactory`·만료 캐시 SWR, 5.9절 백엔드 Graceful Shutdown·타임아웃 격리·오프라인 세션 보존 및 복약 체크 임시 큐 재전송 규칙) 및 `API_SPEC.md` v1.3.0(6.1, 6.2, 7.1, 7.3, 9.2절) 개정 완료
    - `front/.md/docs/*` 4종(`API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`, `BACKEND_RECOMMENDATIONS.md`) 동기화 완료
    - `TASKS.md` Phase 07 백로그(`DEV-01~03`, `QA-01`, `PM-02`) 등록, `TASKS_PHASE_07.md` 원문 보관 및 `Recent Completions` 5개 제한 준수
    - 수정·신규 문서 전체 UTF-8 인코딩, CJK/치환문자(`U+FFFD`) 0건, Markdown 링크 실존 및 제품 소스 코드 무변경 확인 완료
  - 작업 상세 결과:
    - **현황 진단 및 아키텍처 확정**:
      - **오프라인·서버 장애 가용성 (`Option 2-A + 2-B`)**: 백엔드에 `server.shutdown: graceful`(`20s`), Redis 단기 타임아웃(`connect 500ms / read 1000ms`), 식약처 API 타임아웃(`connect 2000ms / read 3500ms`) 및 만료 캐시 Stale-While-Revalidate(SWR)를 도입하고, 프론트엔드에는 `status === 0`·`502~504`/타임아웃 시 세션 보존, `sw.js` App Shell 캐싱·조회 스냅샷 폴백, 오프라인 복약 체크 임시 큐(`phill-log-offline-intake-queue`, `logId`별 최종 상태 병합 + `actualTakenAt` 보존 + `MISSED → TAKEN`/`SKIPPED` 허용 + `400 INTAKE_INVALID_STATUS_TRANSITION` 중복 차감 방지 및 정상 디큐) 연동 규격을 확정함.
      - **외부 API 속도 개선 및 "필요한 것만 가져오기" (`Option 3-A`)**:
        1. `MfdsDurClient.fetchSafetyBundleByItemSeq` 내 8종 직렬 호출(`~2.4~4.0초`)을 Virtual Threads 8종 동시 병렬 호출(`~0.4초`)로 전환하고, 병용금기만 `numOfRows=100` 유지·나머지 단일 품목 규칙 7종은 `numOfRows=10`으로 축소하며 8종 부분 폴백(Partial Fallback) 및 `JdkClientHttpRequestFactory`(HTTP/2 + Keep-Alive 커넥션 풀)를 적용함.
        2. **Tier 1 (`GET /api/v1/drugs/search`)**: 허가목록 검색 시 수신한 기본 식별정보·주성분·낱알 이미지(`bigPrdtImgUrl`)를 로컬 `drug_caches`에 경량 요약 상태(`permitSyncedAt = null` 및 상세 본문 미채움)로 선반영하여 후속 이미지 재조회 API 호출을 제거함.
        3. **Tier 2 (`POST .../medications/dur-check`, `POST .../medications`)**: DUR 평가와 약물 등록에 불필요한 대용량 허가 상세 XML 4종(`EE/UD/NB/PN_DOC_DATA`) 및 `e약은요` 호출을 생략하고 **품목 기본정보 + DUR 8종**만 선택 조회하며, `dur-check` 후보 약물(`1`~`20`건)을 배치 캐시 조회 후 미캐시 품목만 Virtual Threads로 일괄 병렬 동기화함.
        4. **Tier 3 (`GET /api/v1/drugs/{itemSeq}`)**: 상세 본문 미동기화 상태일 때만 허가 상세 XML + `e약은요`를 병렬 호출해 전체 상세 필드를 채우며, 이미 상세 완결된 캐시가 TTL 만료된 경우 기존 캐시를 즉시 반환하고 백그라운드 Virtual Thread에서 비동기 갱신(SWR)함.
    - **명세 개정 및 프론트엔드 문서 동기화**: [SRS.md](../../docs/SRS.md) v1.3.0, [API_SPEC.md](../../docs/API_SPEC.md) v1.3.0 개정 및 프론트엔드 [API_SPEC.md](file:///C:/dev/work/phil-log/front/.md/docs/API_SPEC.md), [FRONTEND_HANDOFF.md](file:///C:/dev/work/phil-log/front/.md/docs/FRONTEND_HANDOFF.md), [PROJECT_OVERVIEW.md](file:///C:/dev/work/phil-log/front/.md/docs/PROJECT_OVERVIEW.md), [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) 동기화를 완료함.
    - **Phase 07 WBS 할당**: [TASKS.md](../TASKS.md)에 `TASK-P07-DEV-01`~`DEV-03`, `TASK-P07-QA-01`, `TASK-P07-PM-02`를 등록하고 `Recent Completions`를 최근 5건(`TASK-P07-PM-01`, `TASK-P06-PM-02`, `TASK-P06-QA-01`, `TASK-P06-DEV-03`, `TASK-P06-DEV-02`)으로 유지함.
  - 검증 결과:
    - 백엔드·프론트엔드 관련 문서 UTF-8 인코딩 및 CJK·치환문자(`U+FFFD`) 0건, Markdown 링크 실존 여부, 양방향 `API_SPEC.md` 39개 엔드포인트 및 참조 치환 3줄 외 100% 일치, `TASKS.md` `Recent Completions` 5건 제한 준수, `git status` 기준 제품 소스 코드 무변경 확인 완료.

---

- [x] `TASK-P07-DEV-01` 식약처 OpenAPI `JdkClientHttpRequestFactory` 커넥션 풀 전환, `MfdsDurClient` 8종 완전 병렬화·부분 폴백 및 `numOfRows` 차등 경량화 구현
  - 완료일: 2026-11-15 | GitHub Issue: #14
  - 담당: DEV | 우선순위: P1 | Phase: 07 | 선행 조건: `TASK-P07-PM-01`
  - 목표: [SRS.md](../../docs/SRS.md) 5.6절 및 [API_SPEC.md](../../docs/API_SPEC.md) 6.2절에 따라 식약처 OpenAPI `RestClient`를 `java.net.http.HttpClient` 기반 `JdkClientHttpRequestFactory`(HTTP/2 + Keep-Alive 커넥션 풀)로 전환하고, `MfdsDurClient.fetchSafetyBundleByItemSeq` 내부의 8개 DUR 엔드포인트 직렬 호출을 Java 25 Virtual Threads 동시 병렬 호출로 전환하며, 병용금기(`numOfRows=100`) 외 단일 품목 규칙 7종의 요청 행 수를 `numOfRows=10`으로 축소하고 8종 부분 폴백(일부 실패 시 성공 항목 보존, 8종 전체 실패 시에만 예외)을 구현한다.
  - 완료 기준 (DoD):
    - `MfdsResponseSupport.createRestClientBuilder`의 `JdkClientHttpRequestFactory` 적용 및 연결/읽기 타임아웃 정상 동작 확인
    - `MfdsDurClient.fetchSafetyBundleByItemSeq` 8종 동시 병렬 실행(인위적 지연 부여 시 합산 시간이 아닌 단일 최대 시간 내 완료), `numOfRows`(`100` vs `10`) 파라미터 구분, 일부 오퍼레이션 오류 시 부분 폴백 및 8종 전체 오류 시 예외 전파 단위 테스트 통과
  - 작업 상세 결과:
    - **`JdkClientHttpRequestFactory` 커넥션 풀 전환**: `MfdsResponseSupport.createRestClientBuilder` 및 `createRequestFactory`에서 매 요청마다 신규 소켓을 맺던 `SimpleClientHttpRequestFactory`를 `java.net.http.HttpClient`(`HTTP_2`, `connectTimeout`, `Redirect.NORMAL`, Keep-Alive 커넥션 풀) 기반 `JdkClientHttpRequestFactory`(`setReadTimeout`)로 전환하고 기본 타임아웃(`DEFAULT_CONNECT_TIMEOUT_MS = 2000`, `DEFAULT_READ_TIMEOUT_MS = 3500`)을 동기화함.
    - **DUR 8종 Virtual Threads 완전 병렬화·차등 `numOfRows`·부분 폴백**: `MfdsDurClient.fetchSafetyBundleByItemSeq(String itemSeq)` 내부 8종 오퍼레이션 호출을 `Executors.newVirtualThreadPerTaskExecutor()` 기반 8개 동시 병렬 호출로 전환함. 병용금기(`getUsjntTabooInfoList03`)는 `CONCOMITANT_BUNDLE_PAGE_SIZE = 100`, 나머지 단일 품목 규칙 7종(`getSpcifyAgrdeTabooInfoList03`, `getPwnmTabooInfoList03`, `getCpctyAtentInfoList03`, `getMdctnPdAtentInfoList03`, `getOdsnAtentInfoList03`, `getEfcyDplctInfoList03`, `getSeobangjeongPartitnAtentInfoList03`)은 `SINGLE_RULE_BUNDLE_PAGE_SIZE = 10`으로 차등 요청하며, `executeBundleCall`/`BundleCallOutcome`을 통해 1~7종 실패 시 경고 로그 후 빈 리스트(`List.of()`)로 부분 폴백하고 8종 전원 실패(`failureCount == 8`) 시에만 `BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR)`를 던지도록 구현함.
    - **단위 테스트 보강**: `MfdsResponseSupportTest`에 `JdkClientHttpRequestFactory` 생성 및 내장 `HttpServer` 기반 읽기 타임아웃(`150ms`) 강제 검증 케이스를 추가하고, `MfdsDurClientTest`에 `CountDownLatch(8)` 동시 진입 검증·`numOfRows`(`100` vs `10`) 쿼리 검증·부분 폴백(2/8 실패 시 성공 항목 보존)·전원 실패(8/8 실패 시 `DRUG_EXTERNAL_API_ERROR`) 테스트를 추가함.
  - 검증 결과:
    - `.\gradlew.bat test check --rerun-tasks --no-daemon` 실행 결과 전체 **44개 테스트 클래스 / 203개 테스트 케이스 100% 통과**(통과 203, 실패 0, 오류 0, 건너뜀 0) 확인 완료.

---

- [x] `TASK-P07-DEV-02` 의약품 3단계 선택적 조회(Tier 1 검색 요약 선캐싱 · Tier 2 `dur-check`/등록 경량·다건 병렬화 · Tier 3 상세 지연 로드) 및 만료 캐시 SWR 구현
  - 완료일: 2026-11-15 | GitHub Issue: #16
  - 담당: DEV | 우선순위: P1 | Phase: 07 | 선행 조건: `TASK-P07-DEV-01`
  - 목표: [SRS.md](../../docs/SRS.md) 5.6절 및 [API_SPEC.md](../../docs/API_SPEC.md) 6.1, 6.2, 7.1, 7.3절에 따라 "필요한 시점에 필요한 데이터만 가져오는" 3단계 선택적 조회 아키텍처와 만료 캐시 Stale-While-Revalidate(SWR)를 구현한다.
  - 완료 기준 (DoD):
    - **Tier 1 (`searchDrugs`)**: 허가목록 검색 결과(`itemSeq`, `itemName`, `entpName`, `etcOtcName`, `mainIngredient`, `cancelName`, `itemImageUrl`)를 로컬 `DrugCache`에 경량 요약 상태(`permitSyncedAt = null` 및 장문 본문 미채움, 기존 상세/e약은요 필드가 있으면 보존)로 Upsert 선반영하여 후속 이미지 재조회(`resolveMissingImageFromPermitList`) 중복 호출 제거 확인
    - **Tier 2 (`checkDurSafety` & `createMedication`)**: `dur-check` 및 약물 등록 시 대용량 허가 상세 XML(`getDrugPrdtPrmsnDtlInq08`) 및 `e약은요`를 호출하지 않고 품목 기본정보 + `DrugDurCache`(DUR 8종 병렬)만 선택 동기화하며, `MedicationService.checkDurSafety` 다건 후보(`1`~`20`건)를 배치 캐시 조회(`findByItemSeqIn`) + 미캐시 품목 Virtual Threads 일괄 병렬 동기화로 전환 확인
    - **Tier 3 (`getDrugDetail`) & SWR**: `DrugCache`가 경량 요약 상태일 때만 허가 상세 XML + `e약은요`를 병렬 호출해 상세 본문을 채우며, 이미 상세 완결된 `DrugCache`/`DrugDurCache`가 TTL 만료된 경우 기존 캐시를 즉시 반환하고 백그라운드 Virtual Thread에서 비동기 갱신(중복 In-Flight 방지 포함)하는 단위·통합 테스트 통과
  - 작업 상세 결과:
    - **Tier 1 경량 요약 선캐싱**: `DrugCache`에 `isLightweightSummary()` 및 `updateLightweightSummary(...)`를 추가하고, `DrugService.searchDrugs`에서 허가 목록 검색 결과를 로컬 `drug_caches`에 경량 요약 상태(`permitSyncedAt = null`, 기존 상세/`e약은요` 필드 보존)로 즉시 Upsert 선반영하도록 구현함.
    - **Tier 2 경량·다건 병렬 동기화**: `DrugService`에 `getOrSyncLightweightDrugByItemSeq` 및 `getOrSyncLightweightDrugsByItemSeqs`를 신설하고 `MedicationService.createMedication`·`checkDurSafety`에 연동함. 로컬 캐시 보유 품목(Tier 1 검색 요약 포함)은 품목 외부 API 호출 `0회`로 생략하고, 미캐시 품목만 Virtual Threads로 일괄 동시 병렬 호출(경량 허가목록 `searchPermitList` + DUR 8종 병렬, 허가목록 미존재 시에만 상세/`e약은요` 폴백)하도록 전환함.
    - **Tier 3 상세 지연 로드 및 만료 캐시 SWR**: `DrugService.getOrSyncDrugCacheByItemSeq` 및 `getOrSyncDurCacheByItemSeq`에서 `DrugCache`가 경량 요약 상태(`isLightweightSummary() == true`)일 때만 허가 상세 XML + `e약은요`를 병렬 호출해 본문을 지연 로드하며(Tier 1 이미지 보유 시 이미지 재호출 생략), 이미 상세 완결된 캐시가 TTL 만료된 경우에는 기존 캐시를 즉시 반환하고 `inFlightSwrItemSeqs`(`ConcurrentHashMap.newKeySet()`) 중복 방지 기반 백그라운드 Virtual Thread(`Thread.ofVirtual()`)에서 비동기 갱신(`triggerBackgroundSwrRefresh`)하도록 구현함.
  - 검증 결과:
    - `DrugServiceTest` 3종 시나리오(Tier 1→Tier 3 지연 로드 및 중복 이미지 호출 생략, Tier 2 다건 Virtual Threads 병렬 경량 동기화, Tier 3 만료 캐시 SWR 즉시 반환 및 In-Flight 중복 방지) 및 `MedicationServiceTest` 갱신 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 **44개 테스트 클래스 / 206개 테스트 케이스 100% 통과**(통과 206, 실패 0, 오류 0, 건너뜀 0) 확인 완료.

---

- [x] `TASK-P07-DEV-03` 서버 업데이트·일시 멈춤 대비 Graceful Shutdown(`20s`), Redis/외부 API 타임아웃 가드 설정 및 오프라인 복약 체크 재전송 호환 검증 테스트 보강
  - 완료일: 2026-11-15 | GitHub Issue: #18
  - 담당: DEV | 우선순위: P1 | Phase: 07 | 선행 조건: `TASK-P07-PM-01`
  - 목표: [SRS.md](../../docs/SRS.md) 5.9절 및 [API_SPEC.md](../../docs/API_SPEC.md) 9.2절에 따라 백엔드 무중단/우아한 종료 및 외부 의존성 단기 타임아웃 가드를 구성하고, 프론트엔드 오프라인 복약 체크 임시 큐(`Option 2-B`) 재전송 시나리오(`actualTakenAt` 보존, 오프라인 중 `MISSED` 자동 전환된 로그의 `TAKEN`/`SKIPPED` 복구 전이, 동일 상태 중복 재전송 시 `400 INTAKE_INVALID_STATUS_TRANSITION` 및 수량 중복 차감 방지)의 백엔드 계약을 검증·보강한다.
  - 완료 기준 (DoD):
    - `application.yaml`에 `server.shutdown: graceful`, `spring.lifecycle.timeout-per-shutdown-phase: 20s`, `spring.data.redis.connect-timeout: 500ms`, `spring.data.redis.timeout: 1000ms`, 식약처 API 기본 타임아웃(`connect 2000ms / read 3500ms`) 반영 확인
    - 오프라인 큐 재전송 시나리오(과거 `actualTakenAt` 타임스탬프 보존, `MISSED → TAKEN`/`SKIPPED` 전이 및 잔여 수량 1회 차감, 타 기기/직전 요청으로 이미 동일 상태일 때 `400 INTAKE_INVALID_STATUS_TRANSITION` 반환 및 수량 불변) 통합 테스트 통과
  - 작업 상세 결과:
    - **Graceful Shutdown 및 단기 타임아웃 가드 설정**: `src/main/resources/application.yaml`, `src/test/resources/application.yaml`, `.env.example`에 `server.shutdown: graceful`, `spring.lifecycle.timeout-per-shutdown-phase: 20s`, `spring.data.redis.connect-timeout: 500ms`, `spring.data.redis.timeout: 1000ms` 및 식약처 3종 OpenAPI(`mfds.easy-drug`, `mfds.permit`, `mfds.dur`) 기본 타임아웃(`connect-timeout-ms: 2000`, `read-timeout-ms: 3500`)을 반영함.
    - **설정 바인딩 및 오프라인 복약 체크 재전송(`Option 2-B`) 단위·통합 테스트 보강**:
      - `PhillLogBackApplicationTests`에 Spring 컨텍스트 프로퍼티 바인딩(`MfdsEasyDrugProperties`, `MfdsPermitProperties`, `MfdsDurProperties`) 및 `src/main/resources/application.yaml` 원본 YAML 프로퍼티 검증 테스트를 추가함.
      - `IntakeLogServiceTest` 및 `DrugMedicationScheduleIntakeIntegrationTest`에 오프라인 중 `MISSED`로 자동 전환된 복약 기록의 `TAKEN`/`SKIPPED` 복구 전이, 오프라인 실제 복용 시각(`actualTakenAt`) 보존, 잔여 수량(`remainingQuantity`) 1회 차감, 공동 보호자/직전 요청으로 이미 동일 상태(`TAKEN`, `SKIPPED`, `PENDING`)일 때 `400 INTAKE_INVALID_STATUS_TRANSITION` 반환 및 수량 중복 차감·복원 방지를 검증하는 단위·통합 테스트를 추가함.
  - 검증 결과:
    - `.\gradlew.bat test check --rerun-tasks --no-daemon` 실행 결과 전체 **44개 테스트 클래스 / 209개 테스트 케이스 100% 통과**(통과 209, 실패 0, 오류 0, 건너뜀 0) 확인 완료.

---

- [x] `TASK-P07-QA-01` Phase 07 외부 API 3단계 선택적 조회·DUR 8종 병렬 속도·SWR 폴백·Graceful Shutdown 및 오프라인 큐 재전송 통합 QA 검증
  - 완료일: 2026-11-15
  - 담당: QA / DevOps | 우선순위: P1 | Phase: 07 | 선행 조건: `TASK-P07-DEV-01`, `TASK-P07-DEV-02`, `TASK-P07-DEV-03`
  - 목표: Phase 07 전체 구현 산출물에 대해 3단계 선택적 조회(Tier 1~3 호출 횟수 및 응답 시간), DUR 8종 및 다건 `dur-check` 병렬화, 만료 캐시 SWR 및 외부 장애 폴백, Graceful Shutdown·타임아웃 설정, 오프라인 복약 체크 재전송 호환성 및 전체 회귀 테스트를 종합 검증한다.
  - 완료 기준 (DoD):
    - `./gradlew clean test check --no-daemon` 전체 테스트 클래스·케이스 100% 통과 (실패·오류·건너뜀 0건)
    - 로컬 PostgreSQL·Redis 연동 실서버 기동 상태에서 Tier 1 검색 요약 선캐싱 → Tier 2 다건 `dur-check` 경량 병렬 점검 → Tier 3 상세 지연 로드 및 오프라인 복약 체크 재전송 E2E 스모크 검증 완료
  - 작업 상세 결과:
    - **Phase 07 전담 E2E 통합 테스트(`Phase07TieredDrugSwrResilienceIntegrationTest`) 신설 및 검증**:
      - `src/test/java/com/phillog/domain/drug/Phase07TieredDrugSwrResilienceIntegrationTest.java`에 3대 엔드투엔드 통합 시나리오를 구현함.
      - **시나리오 1 (Tier 1 → Tier 2 → Tier 3 선택적 조회 파이프라인)**: Tier 1 검색(`GET /api/v1/drugs/search`) 시 허가상세 XML·`e약은요`·DUR 호출 없이 `drug_caches`에 경량 요약(`isLightweightSummary() == true`, `permitSyncedAt = null`, 이미지·주성분·구분 포함) 선캐싱 → Tier 2 다건 사전 점검(`POST .../medications/dur-check`) 및 약물 등록(`POST .../medications`) 시 선캐시 품목은 품목 API 재호출을 생략하고 미캐시 품목만 Virtual Threads(`CountDownLatch(2)`)로 동시 병렬 경량 동기화(허가상세 XML·`e약은요` 호출 `0회`) → Tier 3 상세 조회(`GET /api/v1/drugs/{itemSeq}`) 진입 시에만 허가상세 XML + `e약은요`를 지연 로드하여 `isLightweightSummary() == false`로 전환하되 Tier 1에서 확보한 이미지 URL과 Tier 2에서 동기화한 `DrugDurCache` 재호출을 생략함을 검증함.
      - **시나리오 2 (만료 캐시 SWR 비동기 갱신·중복 방지 및 외부 API 장애 폴백)**: TTL(`168h`)이 만료된(`200h` 경과) 상세 완결 `DrugCache`/`DrugDurCache` 조회 시 백그라운드 Virtual Thread SWR이 블로킹된 상태에서도 사용자 HTTP 응답은 즉시 기존 캐시(`200 OK`)를 반환하고, In-Flight 중 동시 요청의 중복 외부 호출을 차단하며, 백그라운드 갱신 완료 후 차기 요청에서 최신 본문·DUR 요약이 반환됨과 외부 API 전면 장애 시 기존 캐시/로컬 DB 폴백(`200 OK`)을 검증함.
      - **시나리오 3 (백엔드 배치 `MISSED` 전환 연동 오프라인 복약 체크 큐 `Option 2-B` 재전송)**: `IntakeNotificationBatchService.processMissedIntakeLogs`로 유예 시간 경과 로그 2건을 실제 `MISSED`로 전환한 뒤, 오프라인 큐 재전송(`PATCH .../intake-logs/{logId}/status`) 시 `MISSED -> TAKEN` 복구 전이·클라이언트 과거 `actualTakenAt` 타임스탬프 보존·잔여 수량(`6.0 -> 4.5`) 1회 차감 및 `lowStockWarning = true` 전환, 다중 기기/타임아웃 재시도에 의한 동일 `TAKEN` 중복 재전송 시 `400 INTAKE_INVALID_STATUS_TRANSITION` 차단 및 수량 불변(`4.50`), `MISSED -> SKIPPED` 복구 전이 시 수량 불변을 검증함.
    - **로컬 PostgreSQL + Redis + 식약처 OpenAPI 실서버(`--server.port=18080`) E2E 스모크 검증**:
      - **Tier 1 검색 선캐싱**: `GET /api/v1/drugs/search?keyword=타이레놀정500밀리그람` 호출 시 Cold MISS `678ms`, Redis HIT `17ms` 응답을 확인하고, PostgreSQL `drug_caches`(`202106092`)에 `permit_synced_at IS NULL = true`, `efcy_qesitm IS NULL = true`, `item_image_url IS NOT NULL = true`, `drug_dur_caches = 0건`으로 경량 요약만 선저장됨을 확인함.
      - **Tier 2 다건 `dur-check` 병렬 경량 점검 및 약물 등록**: `POST /api/v1/profiles/{profileId}/medications/dur-check`(`["202106092", "199001012"]`) 호출 시 Cold 병렬 동기화 `2,792ms`, Warm 캐시 `21ms`로 응답하며, PostgreSQL `drug_dur_caches` 2건이 생성되는 동안 `drug_caches` 2건 모두 `permit_synced_at IS NULL = true`, `efcy_qesitm IS NULL = true` 경량 상태로 유지됨(약물 등록 직후에도 동일)을 확인함.
      - **Tier 3 상세 지연 로드 및 실서버 SWR 비동기 갱신**: `GET /api/v1/drugs/202106092` 호출(`945ms`) 직후 PostgreSQL `drug_caches`가 `permit_synced_at IS NOT NULL = true`, `efcy_qesitm IS NOT NULL = true`, `data_source = HYBRID`로 완결 전환됨을 확인함. 이어서 `last_synced_at`을 과거(`NOW() - 200h`, `efcy_qesitm = 'SWR_STALE_MARKER'`)로 만료시킨 뒤 재조회 시 **`23ms`** 만에 `SWR_STALE_MARKER`를 즉시 반환하고, 백그라운드 Virtual Thread가 약 `800ms` 내에 식약처 OpenAPI로부터 실제 효능 텍스트(`82자`)를 비동기 재동기화함을 실증함.
      - **오프라인 복약 체크 큐(`Option 2-B`) 재전송**: PostgreSQL `intake_logs`에서 `MISSED` 상태인 로그에 과거 `actualTakenAt`을 담아 `TAKEN` 재전송 시 `200 OK`(`MISSED -> TAKEN`, 과거 시각 보존, 잔여 수량 `6.0 -> 4.50`), 중복 `TAKEN` 재전송 시 `400 INTAKE_INVALID_STATUS_TRANSITION`(DB 수량 `4.50` 불변), `SKIPPED` 재전송 시 `200 OK`(`MISSED -> SKIPPED`, 수량 `4.50` 유지) 동작을 확인 후 임시 QA 데이터를 전량 정리함.
  - 검증 결과:
    - `.\gradlew.bat clean test check --no-daemon` 실행 결과 전체 **45개 테스트 클래스 / 212개 테스트 케이스 100% 통과**(통과 212, 실패 0, 오류 0, 건너뜀 0).
    - `src/main/java` 프로덕션 코드 변경 0건 및 로컬 PostgreSQL·Redis·식약처 OpenAPI 연동 실서버 스모크 검증 통과 확인 완료.

---

- [x] `TASK-P07-PM-02` Phase 07 완료 검수, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 문서 최종 동기화
  - 완료일: 2026-11-15
  - 담당: PM | 우선순위: P1 | Phase: 07 | 선행 조건: `TASK-P07-QA-01`
  - 목표: `TASK-P07-DEV-01~03` 및 `TASK-P07-QA-01` 완료 산출물 검수 후 명세-구현 일치 점검, `FEATURES.md`·`README.md` 릴리스 반영, `front/.md/docs/*` 최종 구현 완료 상태 갱신 및 [BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) 4절 `완료(Resolved)` 전환을 완료한다.
  - 완료 기준 (DoD):
    - `TASKS_PHASE_07.md` 원문 보관 누락 없음 및 `Recent Completions` 5개 제한 준수 확인
    - `FEATURES.md`·`README.md` 및 `front/.md/docs/*` 4종(실존 파일·링크·UTF-8·CJK) 최종 무결성 검증 완료
  - 작업 상세 결과:
    - **산출물 및 명세-구현 정합성 검수**: `qa/task-p07-qa-01` 리비전(`65615ac`) 기준 `application.yaml`(Graceful Shutdown `20s`, Redis `500ms/1000ms`, 식약처 3종 API `2000ms/3500ms`), `MfdsResponseSupport`(`JdkClientHttpRequestFactory` HTTP/2 Keep-Alive), `MfdsDurClient`(8종 Virtual Threads 병렬·`numOfRows` `100` vs `10`·부분 폴백) 및 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 45개 클래스 / 212개 테스트 100% 통과를 직접 재확인함.
    - **릴리스·명세·프론트엔드 문서 최종 동기화**:
      - `back/README.md` 5절 로드맵에 Phase 07 완료 항목 추가 및 `back/.md/root/FEATURES.md` 2026-11-15 변경 이력에 `TASK-P07-PM-02` 반영.
      - `back/.md/docs/API_SPEC.md` 및 `front/.md/docs/API_SPEC.md`의 구현 상태 안내를 Phase 07 구현·QA 검증 완료 상태로 현행화(양방향 참조 치환 3줄 외 100% 일치).
      - `front/.md/docs/FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md` 구현 상태를 Phase 01~07 완료(`45개 클래스 / 212개 테스트`)로 갱신하고, `BACKEND_RECOMMENDATIONS.md` 4절을 `완료 (Resolved — Phase 07 백엔드 구현 및 E2E QA 검증 완료)`로 전환함.
      - `TASKS_PHASE_07.md` 원문 보관 및 `TASKS.md` `Recent Completions` 5건 제한 준수(`TASK-P07-PM-01` 회전 아웃).
  - 검증 결과:
    - `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 45개 테스트 클래스 / 212개 테스트 케이스 통과(통과 212, 실패 0, 오류 0, 건너뜀 0) 재확인.
    - `verify_p07_pm02.ps1` 실행 결과 관련 문서 10종 UTF-8(No BOM)·CJK/치환문자 0건·깨진 링크 0건, 양방향 `API_SPEC.md` 참조 3줄 외 100% 일치, `Recent Completions` 5건·`TASKS_PHASE_07.md` 6건 보관 및 제품 소스 코드 무변경 확인 완료.

