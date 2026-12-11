# 약이음 백엔드 (yakieum-back)

약 복용 일정 관리, 복약 여부 기록, 다중 프로필 및 보호자 공유, 식약처 의약품·DUR 조회 기능을 제공하는 REST API 서버 저장소다.

- **운영 서비스**: https://yakieum.ttagyulab.com
- **API 엔드포인트 기준**: `/api/v1` (헬스체크 `/api/health`, 서버리스 스케줄러 내부 트리거 `/api/internal/scheduler`)

---

## 프로젝트 개요

`yakieum-back`은 별도로 분리된 PWA 프론트엔드(`yakieum-front`)에 REST API를 제공하는 백엔드 애플리케이션이다. 회원 인증, 복용 대상자 프로필 및 보호자 권한 제어, 식약처 공공데이터 캐싱·동기화, 하이브리드 복약 스케줄링, 동시 복약 체크 상태 전이, Web Push 알림 발송, 처방전 OCR 초안 생성, 복약 통계·리포트 집계를 처리한다.

- **코드 및 인터페이스 규모**: `src/main/java` 295개 Java 파일(9개 도메인 패키지 + `global`), 22개 컨트롤러, **72개 REST API**, **39개 표준 `ErrorCode`**, PostgreSQL **14개 테이블**(Flyway `V1`~`V6`)

---

## 서비스 연동 화면 예시

프론트엔드 화면은 본 저장소의 REST API가 반환하는 데이터 구조를 확인하기 위한 참고 자료로 첨부한다.

| 오늘 복약 대시보드 · 체크리스트 | 식약처 의약품 상세 · DUR 안전 요약 |
| :---: | :---: |
| ![오늘 복약 대시보드 및 체크리스트](.md/docs/images/dashboard-today.png) | ![식약처 의약품 상세 및 DUR 안전 요약](.md/docs/images/drug-detail-dur.png) |
| 다중 프로필 요약 집계(`GET /api/v1/dashboard/today`) 및 On-Demand 체크리스트·복약 상태 전이(`intake-logs`) | 허가정보·`e약은요`·DUR 8종 병렬 조회 및 SWR 캐시 기반 상세 응답(`GET /api/v1/drugs/{itemSeq}`) |

| 식약처 낱알 식별 로컬 카탈로그 검색 | 병원·약국 복약 요약 리포트 |
| :---: | :---: |
| ![식약처 낱알 식별 검색](.md/docs/images/pill-identify.png) | ![병원·약국 복약 요약 리포트](.md/docs/images/medical-report.png) |
| 로컬 PostgreSQL 25,500여 건 마스터(`pg_trgm` GIN 5종) + Redis 6시간 캐시 조회(`GET /api/v1/drugs/identify`) | 프로필·활성 약물·교차 DUR·소진 D-Day·순응도·PRN·이상반응 단일 집계(`GET .../reports/medical-summary`) |

---

## 시스템 아키텍처 및 운영 구성

```mermaid
flowchart LR
    Client["PWA Client (Vercel)"] -->|"HTTPS REST /api/v1"| CloudRun["yakieum-back (GCP Cloud Run, Java 25)"]
    Scheduler["GCP Cloud Scheduler (3 Jobs)"] -->|"POST /api/internal/scheduler/*"| CloudRun
    CloudRun --> Neon["Neon PostgreSQL 18 (14 Tables, pg_trgm, Flyway V1-V6)"]
    CloudRun --> Upstash["Upstash Redis 7 (Cache, Lock, Token, RateLimit, Smart Gate)"]
    CloudRun --> R2["Cloudflare R2 (Profile Media)"]
    CloudRun --> MFDS["식약처 OpenAPI 4종 (허가·e약은요·DUR·낱알식별)"]
    CloudRun --> External["OAuth2 (Kakao/Google) · Vision OCR · Resend SMTP · Web Push"]
```

- **애플리케이션 런타임**: GCP Cloud Run(`asia-northeast1`, `1Gi` 메모리, `1 CPU`, `min-instances: 0`, `max-instances: 2`, `concurrency: 40`, 요청 타임아웃 `90s`). Java 25 Virtual Threads를 활성화하고 `server.shutdown=graceful`(`timeout-per-shutdown-phase: 20s`)과 비루트 2단계 Docker 이미지(`eclipse-temurin:25-jre-noble`)로 구동한다.
- **데이터베이스·커넥션 풀**: Neon PostgreSQL 18에 Flyway `V1`~`V6` 마이그레이션과 `prod` 프로파일 `ddl-auto: validate`, `open-in-view: false`를 적용한다. 서버리스 환경을 고려해 기본 HikariCP 풀을 `maximum-pool-size: 5`, `minimum-idle: 1`로 제한한다.
- **Redis 계층**: Upstash Redis(TLS, `connect-timeout: 500ms`, `timeout: 1000ms`)에서 Refresh Token, Access Token 무효화 목록, 가입 전 이메일 OTP 및 비밀번호 재설정 1회용 토큰, Rate Limit 카운터, 검색 캐시, 분산 락, 스케줄러 Smart Gate 키를 관리한다.
- **CI/CD**: GitHub Actions에서 PR·푸시 시 테스트·Checkstyle·JaCoCo·Docker 빌드 검증을 수행하고(`ci.yml`), `main` 브랜치 반영 시 Artifact Registry 푸시·Cloud Run 배포·`/api/health` 헬스 체크까지 자동 실행한다(`deploy-cloudrun.yml`).

---

## 기술 스택

| 구분 | 사용 기술 및 버전 | 주요 용도 |
| --- | --- | --- |
| Language / Runtime | Java 25 (Virtual Threads 활성) | 애플리케이션 런타임 및 외부 HTTP 병렬 I/O 처리 |
| Framework | Spring Boot `4.1.2` (WebMVC, Security, Data JPA, Validation, Mail, Actuator) | REST API, 보안 필터 체인, 트랜잭션·영속성, 관측성 |
| Persistence / Migration | PostgreSQL 18, Hibernate `7.4.x`, Flyway (`V1`~`V6`) | 정규화 스키마, `pg_trgm` GIN 인덱스, JSONB 메타데이터, 스키마 버전 관리 |
| Cache / Lock / State | Redis 7 (`spring-boot-starter-data-redis`) | 토큰·OTP 저장, Rate Limiting, 검색 캐싱, 분산 락, Smart Gate |
| Auth / Push / Storage / Mail | JJWT `0.12.6`, `web-push` `5.1.2` (VAPID · `AES128GCM`), AWS SDK v2 S3 (`2.32.32`, `url-connection-client`), SMTP | JWT 서명/검증, Web Push 암호화 발송, Cloudflare R2 객체 저장, 메일 발송 |
| External API | 식약처 공공데이터 OpenAPI 4종, Kakao·Google OAuth2, Vision OCR (`Gemini`/`OpenAI`/`Custom`) | 의약품·DUR·낱알 데이터 연동, 소셜 로그인, 처방전 텍스트 추출 |
| Quality / Observability | Gradle (Kotlin DSL), JUnit 5, Checkstyle `10.26.1`, JaCoCo `0.8.14`, Micrometer Prometheus | 단위·통합 테스트, 정적 분석, 커버리지 계측, Prometheus 메트릭 노출 |
| Infra / Deploy | Docker, GitHub Actions, GCP Cloud Run, GCP Cloud Scheduler, Neon, Upstash, Cloudflare R2, Resend | 컨테이너 패키징, CI/CD, 서버리스 실행·스케줄링, 관리형 데이터 저장소 |

---

## 도메인 모델 및 API 구성

### 핵심 데이터 모델 (Flyway `V1`~`V6`, 14개 테이블)

```mermaid
erDiagram
    USERS ||--o{ PROFILES : "owns"
    USERS ||--o{ PROFILE_SHARES : "shared_with"
    USERS ||--o{ PUSH_SUBSCRIPTIONS : "registers"
    USERS ||--o{ NOTIFICATION_LOGS : "receives"
    PROFILES ||--o{ PROFILE_SHARES : "delegates"
    PROFILES ||--o{ MEDICATIONS : "has"
    PROFILES ||--o{ SYMPTOM_LOGS : "records"
    DRUG_CACHES ||--o{ MEDICATIONS : "references (nullable)"
    DRUG_CACHES ||--o| DRUG_DUR_CACHES : "item_seq"
    MEDICATIONS ||--o{ INTAKE_SCHEDULES : "schedules"
    MEDICATIONS ||--o{ INTAKE_LOGS : "logs"
    MEDICATIONS ||--o{ PRN_INTAKE_LOGS : "prn_logs"
    MEDICATIONS ||--o{ MEDICATION_REFILL_LOGS : "refills"
    INTAKE_SCHEDULES ||--o{ INTAKE_LOGS : "materializes"
```

- 별도 카탈로그 테이블 `pill_identification_items`(Flyway `V5`)는 식약처 낱알 마스터 25,500여 건을 로컬에 적재하며 `drug_shape`, `color_class1`, `color_class2`, `print_front`, `print_back`에 소문자 `pg_trgm` GIN 인덱스 5종을 둔다. `drug_caches`(Flyway `V2`)에도 `item_name` 대상 `pg_trgm` GIN 인덱스 2종을 둔다.
- 모든 핵심 엔티티는 `BIGINT IDENTITY` PK, `OffsetDateTime`(`TIMESTAMPTZ`) 타임스탬프, `BaseTimeEntity` 감사 필드, `@ManyToOne(fetch = FetchType.LAZY)`를 기본 규칙으로 사용한다.

### 도메인별 백엔드 API 요약 (22개 컨트롤러 · 72개 API · 39개 `ErrorCode`)

| 도메인 패키지 | 컨트롤러 / API 수 | 핵심 백엔드 책임 및 주요 경로 |
| --- | :---: | --- |
| `domain/user` | 4 / 13 | 가입 전 6자리 이메일 OTP 선인증(`/api/v1/auth/signup/email-verification/*`), 이메일·카카오·구글 로그인, JWT/Redis Refresh 회전·로그아웃, 비밀번호 재설정(SMTP), 계정 조회·수정·비밀번호 변경·회원탈퇴(`/api/v1/users/me`) |
| `domain/profile` | 2 / 12 | 다중 복용 대상자 프로필 CRUD, 프로필 아바타 전처리·Cloudflare R2 저장(`/api/v1/profiles/{id}/image`), 초대 코드(`YI-XXXX-XXXX`) 기반 보호자 공유 및 역할(`OWNER`·`CAREGIVER_EDITOR`·`VIEWER`) 인가(`/api/v1/profiles/*/shares*`) |
| `domain/drug` | 2 / 3 | 식약처 허가정보·`e약은요`·DUR 8종 3단계 선택적 조회·프로필 맞춤 안전 경고(`/api/v1/drugs/search`, `/api/v1/drugs/{itemSeq}`), 로컬 카탈로그 기반 낱알 식별 검색(`/api/v1/drugs/identify`) |
| `domain/medication` | 3 / 10 | 복용 약물 CRUD(투여경로 6종·단위 10종·그룹명·잔여 수량·소진 예정일 D-Day), 다건 일괄 DUR 사전 점검(`/medications/dur-check`), 처방전 이미지 메모리 OCR 초안·식약처 3단계 폴백 매칭(`/medications/ocr-draft`), 리필 등록·이력(`/refill`, `/refills`) |
| `domain/schedule` | 1 / 5 | 생활 슬롯(`TIME_SLOT`+식전/식후)·지정 시각(`EXACT_TIME`)·시간 간격(`INTERVAL_HOURS`) 하이브리드 스케줄 단건·일괄 등록(`/schedules`, `/schedules/batch`) 및 당일 `IntakeLog` 즉시 보정 |
| `domain/intake` | 5 / 12 | 일일 복약 체크리스트 조회, 단건·일괄 상태 전이(`/status`, `/batch-status`, 오프라인 타임스탬프 보전 및 잔여 수량 연동), Snooze(최대 3회), PRN 기록·간격/일일 횟수 안전 가드(`/intake-logs/prn`), 가족 전체 오늘 대시보드(`/dashboard/today`), 월간 캘린더·순응도·스트릭/취약 시간대 인사이트, CSV(UTF-8 BOM·수식 주입 방어)/JSON 내보내기(`/export`) |
| `domain/notification` | 2 / 11 | Web Push 구독 관리(`/subscriptions`), 알림 유형별 수신 설정·방해 금지 시간(`/preferences`), 30일 인앱 알림 이력함·읽음 처리, 즉시 진단 발송(`/test`), Cloud Scheduler용 내부 HTTP 트리거 3종(`/api/internal/scheduler/{tick,daily-maintenance,low-stock}`) |
| `domain/symptom` | 1 / 4 | 복약 이상반응·증상 메모(심각도 3단계, JSONB 증상 태그 최대 10개, 기간·약물 필터 페이징) CRUD(`/symptoms`) |
| `domain/report` | 1 / 1 | 진료·약국 제시용 통합 복약 요약 리포트(대상자 정보·활성 약물·중복 제거 교차 DUR·정기 순응도·PRN·최근 이상반응 50건) 단일 집계(`/reports/medical-summary`) |
| `global/common` | 1 / 1 | 서버 헬스체크(`GET /api/health`), 공통 응답 래퍼(`ApiResponse<T>`, `PageResponse<T>`), 전역 예외 처리(`GlobalExceptionHandler`, 39개 `ErrorCode`) |

상세 요청·응답 스키마와 에러 코드는 [API_SPEC.md](.md/docs/API_SPEC.md)에서 관리한다.

---

## 주요 백엔드 설계 및 트러블슈팅

### 1. 식약처 OpenAPI 3단계 선택적 조회 · DUR 8종 병렬화 · SWR 캐싱

- **배경/제약**: 식약처 공공데이터는 허가정보·`e약은요`·DUR 8종으로 엔드포인트가 나뉘어 있어 순차 호출 시 응답 지연이 누적되며, 소형 DB 커넥션 풀(`pool=5`)에서 외부 HTTP I/O 동안 DB 트랜잭션을 유지하면 풀 고갈 위험이 있다.
- **구현**:
  - **트랜잭션과 외부 I/O 분리**: `DrugSyncOrchestrator`는 트랜잭션을 열지 않고 외부 HTTP 호출만 수행하며, 영속화는 `DrugCachePersistenceService`의 짧은 트랜잭션에 위임한다.
  - **3단계 선택적 조회**: 검색 목록(Tier 1)은 요약·이미지만 선캐싱하고, 약물 등록·`dur-check`(Tier 2)는 경량 허가정보와 DUR 8종만 조회하며, 상세 조회(Tier 3) 시점에만 장문 XML 본문과 `e약은요` 정보를 지연 로드한다.
  - **Virtual Threads 병렬화 및 SWR**: `MfdsDurClient`는 Virtual Threads로 DUR 8종을 병렬 호출한다. TTL(168시간)이 만료된 캐시 조회 시 기존 캐시를 즉시 반환하고 백그라운드에서 비동기 갱신하며, `ConcurrentHashMap` 키 중복 제거와 `Semaphore(8)` 동시성 상한으로 외부 요청 폭주를 제한한다.
- **트레이드오프**: SWR 경로는 만료 직후 첫 요청에 직전 캐시 데이터를 반환하므로 실시간 반영보다 응답 지연 단축을 우선한다.

### 2. 낱알 식별 로컬 카탈로그 동기화 및 캐시 미스 SQL 정리

- **배경/제약**: 식약처 낱알식별 API(`MdcinGrnIdntfcInfoService03`)는 외형 4종 복합 필터링·정렬을 실시간 페이징으로 처리하기 어렵다. 또한 초기 구현에서는 캐시 미스마다 카탈로그 적재 여부를 확인하려고 `SELECT COUNT(*)`를 실행했고, Base64 `serviceKey`의 `+`/`/`/`=` 문자 미인코딩으로 실 API가 `HTTP 403`을 반환하는 결함이 있었다.
- **구현**:
  - 약 25,500여 건 마스터 데이터를 Virtual Threads + `Semaphore` 병렬 수집과 배치 Upsert(`PillIdentificationBatchRepository`)로 로컬 `pill_identification_items`에 동기화하고, `pg_trgm` GIN 인덱스 5종과 Redis 6시간 Fail-Open 캐시를 결합했다.
  - `PillIdentificationService`에서 매칭 결과(`totalElements > 0`)가 있으면 존재 확인 쿼리를 생략하고, 결과가 `0건`일 때만 `SELECT 1 FROM pill_identification_items LIMIT 1`(`existsAnyItem()`)로 적재 완료 빈 결과와 미동기화 상태를 구분하도록 바꿨다.
  - `MfdsResponseSupport.normalizeServiceKey()`를 `UriUtils.decode` 기반으로 수정하고 `MfdsPillIdentificationClient`에 URI 템플릿 변수 확장(`.encode().buildAndExpand(...)`)을 적용해 `HTTP 403`을 해소했다.
- **유의점**: PostgreSQL `pg_trgm`은 3-gram 기반이므로 2글자 한글 조건(`원형`, `노랑`)만 사용하는 저선택도 질의에서는 PostgreSQL 플래너가 GIN 대신 `ORDER BY item_name LIMIT 20` B-Tree 인덱스 조기 종료 계획을 선택한다.

### 3. 동시 복약 체크 정합성 및 `HikariCP(pool=5)` Self-Deadlock 해소

- **배경/제약**: 다중 보호자가 동일한 복약 일정을 동시에 체크할 때 `READ COMMITTED` 기본 격리 수준에서는 중복 `TAKEN` 전이, 중복 보호자 알림, `Medication.remainingQuantity` Lost Update가 발생한다. 또한 운영 기본 설정인 `DB_POOL_MAX_SIZE=5`에서 `@TransactionalEventListener(AFTER_COMMIT)`가 커넥션 반납 직전에 `REQUIRES_NEW` 트랜잭션(인앱 알림 이력 적재)을 동기 호출하면서 동시 요청 5건 이상에서 커넥션 풀 Self-Deadlock이 발생했다.
- **구현**:
  - **2단계 오름차순 비관적 잠금**: 스키마 변경 없이 `IntakeLogService`(`updateIntakeStatus`, `batchUpdateIntakeStatus`, `snoozeIntakeLog`)에서 비-JOIN `@Lock(LockModeType.PESSIMISTIC_WRITE)` 쿼리로 `IntakeLog.id ASC` → `Medication.id ASC` 순서로 잠금을 획득해 중복 전이·Lost Update·교차 약물 데드락을 방지했다.
  - **트랜잭션 바깥 AOP 대기 분리**: `WebPushNotificationService`의 DB 조회와 인앱 이력 적재를 Virtual Thread(`notificationExecutor`)로 이관하고, `@Transactional` 바깥 순서(`Order: LOWEST_PRECEDENCE - 10`)의 `WebPushDispatchAwaitAdvisor`(`@AwaitWebPushDispatch`)가 외부 DB 커넥션 반납 완료 후에만 `awaitDispatchTimeoutMs`(기본 `8000ms`) 범위 내에서 발송 완료를 대기하도록 분리했다. 커넥션 풀 Self-Deadlock을 해소하면서 Cloud Run 응답 직후 CPU 동결 전 Push 발송 완료 보장도 유지했다.

### 4. 서버리스 스케줄러(Cloud Scheduler)와 Redis Smart Gate

- **배경/제약**: Cloud Run `min-instances: 0` 환경에서는 JVM 내장 `@Scheduled`가 인스턴스 절전 중 실행되지 않는다. 반대로 외부 스케줄러가 매 1분 DB를 직접 조회하면 유휴 시간에도 Neon PostgreSQL이 계속 깨어나 리소스를 소비한다.
- **구현**:
  - `SCHEDULING_ENABLED=false`로 내장 스케줄러를 끄고, GCP Cloud Scheduler 3개 Job이 `X-Scheduler-Secret`(`MessageDigest.isEqual` 상수 시간 검증, Fail-Closed `403`)으로 `/api/internal/scheduler/{tick,daily-maintenance,low-stock}`를 호출한다.
  - `/tick`은 DB 트랜잭션을 열지 않고 먼저 Upstash Redis `yakieum:scheduler:next-due-epoch-sec`를 확인해 도래 시각 이전이면 DB 접속 없이 `skipped=true`로 즉시 반환한다. 스케줄·복약·프로필 변경 시에는 `AFTER_COMMIT` 리스너가 캐시 키를 즉시 삭제한다.
  - Redis 장애 시에는 Fail-Open으로 DB 점검 경로에 진입하고, 분산 락(`SET NX EX` + Lua 해제)도 Fail-Open으로 동작해 알림 누락을 방지한다.
- **트레이드오프**: Redis 장애가 지속되는 동안에는 유휴 DB 절전 차단 효과를 일시 중단하고 DB 직접 조회로 폴백한다.

### 5. 인증·보안, 처방전 OCR 및 프로필 이미지 처리

- **인증·인가**: Stateless JWT Access Token + `HttpOnly` 쿠키 기반 Redis Refresh Token Rotation을 적용하고, 로그아웃·비밀번호 변경/재설정·탈퇴 시 `TokenRevocationService`로 기존 Access Token을 즉시 `401` 무효화한다. 이메일 회원가입은 가입 전 Redis 전용 6자리 OTP(SHA-256 해시, TTL 5분, 60초 쿨다운, 일일 10회, 5회 오입력 폐기) 검증 후 1회용 토큰을 `GETDEL`로 원자 소비한다.
- **Rate Limiting 및 관측성 제한**: `RateLimitFilter`가 인증 5개 경로(IP 기준)와 의약품 검색·테스트 알림·프로필 이미지 업로드 3개 경로(계정 또는 IP 기준)에 Redis 고정 윈도우 `429` 제한을 적용한다. `/actuator/metrics`와 `/actuator/prometheus`는 `ACTUATOR_ALLOWED_CIDRS` 내부망 대역으로만 접근을 제한하고, `/actuator/health`는 `prod`에서 상세 정보를 숨긴다.
- **OCR 및 프로필 이미지**: 처방전 OCR(`/medications/ocr-draft`)은 `@Transactional(propagation = Propagation.NOT_SUPPORTED)`로 DB 커넥션을 점유하지 않으며, 업로드 이미지를 디스크나 DB에 저장하지 않고 메모리에서만 분석한 뒤 3단계 약물명 정규화 매칭과 DUR 점검을 수행한다. 프로필 이미지는 순수 Java `ImageIO`로 5MB·매직 바이트·해상도 및 픽셀 수 상한(Decompression Bomb 방어)을 검증한 뒤 최대 `512×512`px로 축소·재인코딩(EXIF·GPS 제거, 알파 PNG 보존)해 트랜잭션 외부에서 Cloudflare R2에 업로드하고, 교체·삭제·탈퇴 시 `AFTER_COMMIT` 이벤트로 기존 객체를 정리한다.

---

## 성능 및 안정성 검증 요약

로컬 PostgreSQL `18.7` · Redis `7` · 지연 모의 HTTP 서버 실구동 환경(GraalVM JDK 25, Spring Boot `4.1.2`, `prod` 프로파일)에서 핵심 아키텍처 5종과 동시성·SQL·외부 연동 개선 전후를 계측했다. 아래 수치는 로컬 벤치마크 기준이며 실제 클라우드 운영 망(Cloud Run·Neon·Upstash) 레이턴시와는 다르다. 상세 `EXPLAIN (ANALYZE, BUFFERS)` 원문과 측정 조건은 [PERFORMANCE_BENCHMARK.md](.md/docs/PERFORMANCE_BENCHMARK.md)에 기록했다.

### 주요 아키텍처 정량 실측

| 영역 | 측정 조건 | 핵심 실측 결과 |
| --- | --- | --- |
| 낱알 식별 검색 (`pg_trgm` GIN + Redis) | 실 식약처 마스터 25,513건 (`Q1`·`Q2`) | SQL `Seq Scan` 대비 **10.16×~14.22× 단축**(버퍼 `-92.9%~-98.1%`), Redis HIT **`p95 2.14 ms` · DB SQL `0건`** (`C=10` `2,473.85 RPS`) |
| 식약처 DUR 병렬화 · HikariCP · SWR | 지연 모의 서버(`250ms` / `800ms`), `pool=5` | DUR 8종 Virtual Threads **`2,006.10 ms → 274.15 ms` (7.32×)**; 100동시 외부 I/O 중 일반 DB API `p95 11.16 ms` · `pending=0`; SWR 만료 응답 **`p50 7.27 ms` (110×)** · 동시 중복 방지 |
| 서버리스 스케줄러 Smart Gate (Zero-DB) | 유휴 틱 100회 vs DB 우회 50회 | 유휴 틱 **`p50 1.25 ms` (11.01×)** · **Hibernate SQL / HikariCP / `pg_stat_database` 삼중 `0건`** (일 3회 알림 기준 월 43,200틱 중 **99.79%** 유휴 차단 환산) |
| 프로필 이미지 전처리 (`ProfileImageProcessor`) | 4K EXIF JPEG / FHD PNG 4종 (50회) | 4K JPEG `4.01 MB → 66.8 KB` (**`-98.33%`**), EXIF·GPS 메타데이터 `0건`, 알파 PNG 투명도 보존 |
| 핵심 API · 일괄 처리 · Rate Limit | 4프로필 대시보드, 10건 일괄 체크, IP 한도 | `dashboard/today` `C=10` `355.34 RPS`(SQL 7건); `batch-status`(10건) vs 단건 10회 **`p50 7.36×`** · SQL `-72%` · 알림 `-90%`; IP Rate Limit `429` 동시 버스트 오차 `0건` |

### 동시성 · SQL · 외부 연동 개선 (Before vs After)

| 개선 항목 | Before (결함·병목 재현) | After (동일 조건 재측정) |
| --- | --- | --- |
| 동시 복약 체크 정합성 (`PESSIMISTIC_WRITE` 2단계 잠금) | 20스레드 동일 로그 `200 OK` 10~16건·중복 알림 최대 15건; 동일 약물 10로그 `remQty=99.00` (**Lost Update `+9.00`**) | 5/5 라운드 **`200 OK` 1건·`400` 19건**, **`remQty=90.00` (오차 `0.00`)**, 중복 알림·데드락 **`0건`** |
| `HikariCP(pool=5)` 커넥션 풀 Self-Deadlock 해소 | `AFTER_COMMIT` → `REQUIRES_NEW` 중첩으로 10스레드 시 **`30,076.52 ms`** 정지, `500` 50%, 타임아웃 12건, 알림 8/10 유실 | Virtual Thread + 트랜잭션 바깥 AOP 대기로 평균 **`73.63 ms` (408.5×)**, **`200 OK` 10/10**, 타임아웃·유실 **`0건`** |
| 낱알 검색 캐시 미스 `SELECT COUNT(*)` 제거 | 매 캐시 미스 25,513행 풀카운트(`1.650 ms`), `Q1` SQL 2회 / `Q2` SQL 3회, `C=10` 미스 `p95 50.32 ms` | 매칭 `>0` 시 존재 확인 생략(`Q1` 1회 / `Q2` 2회), 0건 시 `LIMIT 1` **`0.022 ms` (75×)**, `C=10` 미스 **`p95 25.47 ms` (`-49.4%`) · RPS `+36.4%`** |
| 식약처 낱알 마스터 `serviceKey` URL 인코딩 수정 | `+`/`/`/`=` 미인코딩으로 1페이지 `HTTP 403` 중단 (`0건`) | URI 템플릿 변수 확장 적용 후 앱 기동 자동 동기화 **256/256페이지 `HTTP 200 OK` · 25,517건 (`13.14초`)** |

### 테스트 및 정적 분석 기준선

- **자동화 테스트**: JUnit 5 **103개 클래스 / 466개 테스트 통과** (`failures=0`, `errors=0`, `skipped=0`)
- **정적 분석**: Checkstyle `main` `0건` · `test` `0건` (`maxWarnings = 0`)
- **코드 커버리지 (JaCoCo)**: Line **`91.55%`** · Instruction **`92.71%`** · Branch **`72.60%`** · Method **`94.71%`** · Class **`99.39%`**

---

## 디렉터리 구조

```text
.
├── .github/workflows/          # GitHub Actions CI 및 GCP Cloud Run CD 파이프라인
├── config/checkstyle/          # Checkstyle 정적 분석 규칙
├── src/main/java/com/yakieum/
│   ├── domain/
│   │   ├── user/               # 회원, JWT·OAuth2 인증, 이메일 OTP, 비밀번호 재설정
│   │   ├── profile/            # 복용 대상자 프로필, 이미지 전처리·R2 연동, 보호자 공유
│   │   ├── drug/               # 식약처 OpenAPI 연동, DUR 8종 병렬화, SWR, 낱알 카탈로그
│   │   ├── medication/         # 복용 약물, 리필·소진 예측, 처방전 OCR 초안
│   │   ├── schedule/           # 하이브리드 복약 스케줄
│   │   ├── intake/             # 복약 체크(2단계 잠금), PRN, 대시보드, 캘린더, 통계, 내보내기
│   │   ├── notification/       # Web Push(AES128GCM), AOP 발송 대기, 설정·이력, Smart Gate 트리거
│   │   ├── symptom/            # 이상반응·증상 메모
│   │   └── report/             # 병원·약국 제시용 통합 복약 요약 리포트
│   └── global/
│       ├── common/             # 공통 응답(ApiResponse/PageResponse), 헬스체크, 베이스 엔티티
│       ├── config/             # Security, JPA, Scheduling 설정
│       ├── error/              # 전역 예외 처리 및 39개 표준 ErrorCode
│       ├── security/           # JWT 필터, Access Token 무효화, Redis Rate Limiting
│       └── storage/            # Cloudflare R2 / Mock 오브젝트 스토리지 어댑터
└── src/main/resources/
    ├── application.yaml        # 프로파일별(local/prod/test) 애플리케이션 설정
    └── db/migration/           # Flyway 스키마 마이그레이션 스크립트 (V1~V6)
```

---

## 관련 문서

- [SRS.md](.md/docs/SRS.md): 도메인 요구사항 정의서 및 전체 ERD 명세
- [API_SPEC.md](.md/docs/API_SPEC.md): REST API 72개 엔드포인트 및 39개 `ErrorCode` 상세 명세
- [PERFORMANCE_BENCHMARK.md](.md/docs/PERFORMANCE_BENCHMARK.md): 정량 성능 벤치마크 및 동시성·SQL Before/After 검증 리포트
- [FEATURES.md](.md/root/FEATURES.md): 구현·검증 완료 기능 카탈로그 및 변경 이력
- [DEPLOYMENT_GUIDE.md](.md/docs/DEPLOYMENT_GUIDE.md): 클라우드 운영 인프라 구성 참고 문서
