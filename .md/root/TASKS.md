# TASKS.md - Single Source of Tasks

[작성 및 수정 규칙]

- 상태 표기: [ ] 대기 | [-] 진행 중 | [x] 완료 | [!] 블로커/이슈. 상태 변경과 블로커 판단은 AGENTS.md의 공통 기준을 따른다.
- 우선순위: P0 (긴급) > P1 (중요) > P2 (개선/선택). 결함의 영향과 긴급도는 AGENTS.md의 분류 기준으로 판단한다.
- 업무 식별: 작업마다 프로젝트 내 고유 작업 ID·Phase·담당·목표·완료 기준(DoD)을 명시한다. 첫 Phase는 01이며 이후 증가시키고, 작업 ID는 보관 후에도 재사용하지 않는다.
- 검증 및 완료: AGENTS.md의 작업 유형별 검증 기준을 적용하고, DoD·실제 결과·검증 범위·증거·미실행 사항을 확인한 뒤 [x]로 변경한다. 다른 역할의 미완료 작업을 임의로 완료 처리하지 않는다.
- 활성 작업 단일화: 진행·대기·보류 업무는 본 파일에서만 관리한다. 완료 원문 보관과 정정 절차는 AGENTS.md의 작업 라이프사이클을 따른다.
- 최근 완료 요약: 완료 작성자가 원문 보관과 링크 확인을 마친 뒤 요약으로 전환한다. 작업 ID·제목·완료일·핵심 결과·검증 범위·원문 링크를 완료 시각 내림차순으로 최대 5개 유지한다. 초과 요약을 제거해도 보관 원문은 유지한다.
- 보관 위치: 본 파일과 같은 디렉터리의 archive/TASKS_PHASE_01.md 등 해당 Phase 파일에 원문을 보관하고 아래 Phase별 보관 목록에 연결한다. 실제 완료 작업이 없으면 빈 보관 파일이나 링크를 미리 만들지 않는다.
- 문서 구분: FEATURES.md에는 구현·검증된 사용자 기능의 현재 명세를 반영하고, 작업 원문과 상세 이력은 Phase별 보관 파일에 유지한다.

---

## 1. Active Tasks (진행 중인 작업)

(현재 진행 중인 작업 없음)

---

## 2. Backlog (대기 중인 작업)

### [PM]

- [ ] `TASK-P04-PM-01` 전체 Phase(01~04) 완료 산출물 종합 검수 및 `FEATURES.md` 릴리스 반영
  - 우선순위: P1
  - Phase: 04
  - 담당: PM
  - 선행 조건: `TASK-P04-QA-01`
  - 목표: Phase 01~04의 모든 완료 작업 보관 원문과 검증 범위를 최종 검수하고, [FEATURES.md](FEATURES.md)에 구현·검증 완료된 사용자 기능 카탈로그 및 변경 이력을 최신화한다.
  - 완료 기준(DoD):
    - `archive/TASKS_PHASE_01.md` ~ `TASKS_PHASE_04.md` 원문 누락·증거 링크·최근 완료 요약 5개 제한 준수 여부 검수 완료
    - `FEATURES.md`의 기능 카탈로그에 전체 도메인 엔드포인트·주요 파일·검증 상태 반영 완료
    - 문서 간 링크 및 UTF-8 인코딩 검증 완료

---

### [DEV]

#### Phase 01: 기반 구축 및 도메인 엔티티 매핑

- [ ] `TASK-P01-DEV-02` 핵심 도메인 엔티티 및 PostgreSQL 18 DDL 매핑 구현
  - 우선순위: P1
  - Phase: 01
  - 담당: DEV
  - 선행 조건: `TASK-P01-DEV-01`, `.md/docs/SRS.md` (완료)
  - 목표: [SRS.md](../docs/SRS.md) 명세서에 정의된 7개 핵심 도메인 엔티티를 JPA 엔티티로 매핑하고 기본 Repository를 구현한다.
  - 완료 기준(DoD):
    - `User`, `Profile`, `ProfileShare`, `DrugCache`, `Medication`, `IntakeSchedule`, `IntakeLog` JPA 엔티티 및 관련 Enum(`AuthProvider`, `RelationshipType`, `Gender`, `ShareRole`, `ShareStatus`, `DosageUnit`, `ScheduleType`, `TimeSlot`, `MealTiming`, `IntakeStatus`) 구현
    - 각 엔티티의 Unique 제약 조건, 인덱스(`@Table(indexes = ...)`), `FetchType.LAZY`, `@JdbcTypeCode(SqlTypes.JSON)` 매핑 반영
    - Spring Data JPA Repository 인터페이스 생성 (QueryDSL 배제, 표준 메서드 쿼리 및 `@Query`/`JpaSpecificationExecutor` 활용)
    - 도메인 연관관계 매핑 및 엔티티 저장/조회 단위 테스트(`@DataJpaTest`) 작성 및 통과

#### Phase 02: 인증/인가 및 다중 프로필·공유 관리

- [ ] `TASK-P02-DEV-01` Spring Security + JWT 인증/인가 및 이메일 회원가입·로그인 API 구현
  - 우선순위: P1
  - Phase: 02
  - 담당: DEV
  - 선행 조건: `TASK-P01-DEV-02`, `TASK-P02-PM-01` (완료 - [API_SPEC.md](../docs/API_SPEC.md))
  - 목표: Stateless JWT 기반 Spring Security 필터 체인과 자체 이메일 회원가입(기본 `SELF` 프로필 자동 생성)·로그인·토큰 재발급(Redis Refresh Token + HttpOnly 쿠키) API를 구현한다.
  - 완료 기준(DoD):
    - Spring Security 7 (`SecurityFilterChain`), BCrypt 비밀번호 암호화, JWT Access/Refresh Token 발급 및 검증 필터 구현
    - 이메일 회원가입(`POST /api/v1/auth/signup`), 로그인(`POST /api/v1/auth/login`), 토큰 재발급(`POST /api/v1/auth/refresh`), 로그아웃(`POST /api/v1/auth/logout`), 내 정보 조회/수정(`GET/PATCH /api/v1/users/me`) API 구현
    - Redis 기반 Refresh Token 저장/만료/회전(Rotation) 처리 및 단위·슬라이스 테스트 통과

- [ ] `TASK-P02-DEV-02` 카카오/구글 OAuth2 소셜 로그인 연동 API 구현
  - 우선순위: P1
  - Phase: 02
  - 담당: DEV
  - 선행 조건: `TASK-P02-DEV-01`
  - 목표: 국내 사용자 및 보호자의 간편 가입을 위해 카카오 및 구글 OAuth2 인가 코드 교환 로그인 연동을 구현한다.
  - 완료 기준(DoD):
    - `AuthProvider`(`KAKAO`, `GOOGLE`) 기반 소셜 사용자 조회/자동 가입(기본 `SELF` 프로필 생성) 및 JWT 발급 로직 구현
    - OAuth2 인가 코드 교환 엔드포인트(`POST /api/v1/auth/oauth2/{provider}`) 구현
    - 외부 OAuth2 응답 모의(Mock) 기반 단위 테스트 통과

- [ ] `TASK-P02-DEV-03` 다중 프로필(`Profile`) CRUD 및 생활 슬롯 기준 시각 설정 API 구현
  - 우선순위: P1
  - Phase: 02
  - 담당: DEV
  - 선행 조건: `TASK-P02-DEV-01`
  - 목표: 단일 계정 내 본인·부모님·자녀 등 다중 복용 대상자 프로필을 생성·관리하고 프로필별 생활 시간대 슬롯(`morning`, `lunch`, `dinner`, `bedtime`)과 미복용 판정 유예 시간을 설정하는 API를 구현한다.
  - 완료 기준(DoD):
    - 프로필 생성(`POST /api/v1/profiles`), 목록 조회(`GET /api/v1/profiles` - 소유 및 공유받은 프로필 포함), 상세 조회(`GET /api/v1/profiles/{profileId}`), 수정(`PATCH /api/v1/profiles/{profileId}`), 삭제(`DELETE /api/v1/profiles/{profileId}` - 기본 `SELF` 삭제 차단) API 구현
    - 프로필 접근 권한 검증 컴포넌트(`ProfileAccessValidator`: 소유자 및 공유 권한 확인) 구현 및 단위 테스트 통과

- [ ] `TASK-P02-DEV-04` 보호자 간 프로필 공유(`ProfileShare`) 초대 코드 및 권한 관리 API 구현
  - 우선순위: P1
  - Phase: 02
  - 담당: DEV
  - 선행 조건: `TASK-P02-DEV-03`
  - 목표: 초대 코드를 통해 다른 보호자(배우자, 형제, 간병인)에게 프로필을 공유하고 권한(`CAREGIVER_EDITOR`, `VIEWER`) 및 미복용 알림 수신 여부를 관리하는 API를 구현한다.
  - 완료 기준(DoD):
    - 초대 코드 생성(`POST /api/v1/profiles/{profileId}/shares/invite`), 초대 코드 수락(`POST /api/v1/profiles/shares/accept`), 공유 보호자 목록 조회(`GET /api/v1/profiles/{profileId}/shares`), 권한 및 알림 설정 수정(`PATCH /api/v1/profiles/{profileId}/shares/{shareId}`), 공유 회수/탈퇴(`DELETE /api/v1/profiles/{profileId}/shares/{shareId}`) API 구현
    - 만료된 초대 코드(`inviteExpiresAt`) 및 중복 수락 예외 처리, `VIEWER`의 쓰기 요청 차단(`403 FORBIDDEN`) 단위 테스트 통과

#### Phase 03: 공공데이터 의약품 연동, 복용약 및 하이브리드 스케줄·복약 체크

- [ ] `TASK-P03-DEV-01` 식약처 'e약은요' 공공데이터 OpenAPI 연동 및 `DrugCache`(JSONB) 캐싱 구현
  - 우선순위: P1
  - Phase: 03
  - 담당: DEV
  - 선행 조건: `TASK-P02-DEV-03`
  - 목표: Spring Framework 7 Declarative HTTP Client(`@HttpExchange`)를 사용하여 식품의약품안전처 'e약은요' API를 연동하고, 온디맨드 검색 결과를 `DrugCache`(PostgreSQL JSONB 포함)에 로컬 캐싱하며 프로필 맞춤형 주의 배지(`warnings`)를 생성한다.
  - 완료 기준(DoD):
    - 식약처 e약은요 HTTP Client 및 타임아웃/예외 격리 핸들링 구현
    - 의약품 검색(`GET /api/v1/drugs/search?keyword=...`) 및 품목기준코드 상세 조회(`GET /api/v1/drugs/{itemSeq}`) API 구현
    - 로컬 DB(`drug_caches`) 우선 조회 및 미존재/만료 시 외부 API 호출 후 Upsert 캐싱 로직, 소아/고령자/알레르기 키워드 주의 매칭 로직 구현 및 Mock 테스트 통과

- [ ] `TASK-P03-DEV-02` 프로필별 복용 약물(`Medication`) CRUD 및 잔여 수량 관리 API 구현
  - 우선순위: P1
  - Phase: 03
  - 담당: DEV
  - 선행 조건: `TASK-P03-DEV-01`
  - 목표: 특정 프로필에 복용 약물(공공데이터 연동 약품 또는 수기 입력 약물/영양제)을 등록하고 복용량·단위·잔여 수량·활성 상태·맞춤형 주의 배지를 관리하는 API를 구현한다.
  - 완료 기준(DoD):
    - 약물 등록(`POST /api/v1/profiles/{profileId}/medications`), 목록 조회(`GET /api/v1/profiles/{profileId}/medications`), 상세 조회(`GET /api/v1/profiles/{profileId}/medications/{medicationId}`), 수정(`PATCH /api/v1/profiles/{profileId}/medications/{medicationId}`), 복용 중단/비활성화(`DELETE /api/v1/profiles/{profileId}/medications/{medicationId}`) API 구현
    - `DrugCache` 참조 약물과 수기 입력(`drugCacheId == null`) 약물 모두 정상 처리 확인 및 단위 테스트 통과

- [ ] `TASK-P03-DEV-03` 하이브리드 복약 스케줄(`IntakeSchedule`) 생성·수정·조회 API 구현
  - 우선순위: P1
  - Phase: 03
  - 담당: DEV
  - 선행 조건: `TASK-P03-DEV-02`
  - 목표: [SRS.md](../docs/SRS.md) 5.1절의 하이브리드 스케줄 규칙(`TIME_SLOT` + 식전/식후 오프셋, `EXACT_TIME`, `INTERVAL_HOURS`)에 따라 복약 스케줄을 생성·관리하는 API를 구현한다.
  - 완료 기준(DoD):
    - `TIME_SLOT` 선택 시 `Profile` 슬롯 기준 시각 및 `MealTiming`(`BEFORE_MEAL` -30분, `AFTER_MEAL` +30분 등) 오프셋을 적용한 `plannedTime` 자동 산출 로직 구현
    - 스케줄 등록(`POST /api/v1/profiles/{profileId}/schedules`), 프로필별 스케줄 목록 조회(`GET /api/v1/profiles/{profileId}/schedules`), 수정(`PATCH /api/v1/profiles/{profileId}/schedules/{scheduleId}`), 삭제/비활성화(`DELETE /api/v1/profiles/{profileId}/schedules/{scheduleId}`) API 구현
    - 슬롯/절대시각/시간간격 유형별 시각 산출 및 요일 필터 검증 단위 테스트 통과

- [ ] `TASK-P03-DEV-04` 일일 복약 기록(`IntakeLog`) 생성 및 3단계 상태 전이(`TAKEN`/`SKIPPED`/`SNOOZED`) API 구현
  - 우선순위: P1
  - Phase: 03
  - 담당: DEV
  - 선행 조건: `TASK-P03-DEV-03`
  - 목표: 일자별 복약 체크리스트(`IntakeLog`)를 하이브리드 선생성/On-Demand 보정 방식으로 조회하고, 복용 완료(`TAKEN`), 건너뜀(`SKIPPED`), 다시 알림(`SNOOZED`), 체크 취소(롤백) 상태 전이 및 잔여 수량 차감/복원 로직을 구현한다.
  - 완료 기준(DoD):
    - 특정 일자(`date`)의 프로필 복약 체크리스트 조회(`GET /api/v1/profiles/{profileId}/intake-logs?date=YYYY-MM-DD`) 시 On-Demand 보정 생성 및 `JOIN FETCH` 조회 구현
    - 복용 상태 체크(`PATCH /api/v1/profiles/{profileId}/intake-logs/{logId}/status` - `TAKEN`, `SKIPPED`, `PENDING` 취소 롤백) 및 `checkedByUser` 기록, `Medication.remainingQuantity` 차감/복원 구현
    - 다시 알림 요청(`POST /api/v1/profiles/{profileId}/intake-logs/{logId}/snooze` - 10분/30분, 최대 3회 제한) 구현 및 단위 테스트 통과

#### Phase 04: Web Push 알림, 미복용 자동 판정 스케줄러 및 복약 통계

- [ ] `TASK-P04-DEV-01` PWA Web Push 구독 관리 및 Java 25 Virtual Threads 기반 비동기 알림 발송 서비스 구현
  - 우선순위: P1
  - Phase: 04
  - 담당: DEV
  - 선행 조건: `TASK-P03-DEV-04`
  - 목표: 클라이언트(PWA)의 Web Push Subscription(Endpoint, p256dh, auth 키)을 등록·관리하고, Java 25 Virtual Threads를 활용해 대량의 복약 알림을 비동기로 발송하는 인프라를 구현한다.
  - 완료 기준(DoD):
    - Web Push 구독 엔티티/저장소 구현 및 구독 등록(`POST /api/v1/notifications/subscriptions`), 해제(`DELETE /api/v1/notifications/subscriptions`) API 구현
    - Virtual Thread Executor 기반 Web Push 발송 인터페이스 및 발송 모듈 구현 (로컬/테스트 환경용 Mock Sender 포함)
    - 구독 등록 및 비동기 발송 단위 테스트 통과

- [ ] `TASK-P04-DEV-02` 자정 로그 선생성, 정시/Snooze 알림 및 미복용(`MISSED`) 자동 판정·보호자 케어 알림 스케줄러 구현
  - 우선순위: P1
  - Phase: 04
  - 담당: DEV
  - 선행 조건: `TASK-P04-DEV-01`
  - 목표: 자정(`00:00`) 일일 `IntakeLog` 선생성 배치, 정시 복약 알림, `nextSnoozeAt` 도래 재알림, 그리고 `scheduledDateTime + missedThresholdMinutes` 경과 시 `MISSED` 자동 전환 및 보호자(`ProfileShare.receiveMissedAlert == true`) 알림 스케줄러를 구현한다.
  - 완료 기준(DoD):
    - 다중 인스턴스 중복 실행 방지를 위한 Redis 분산 락(또는 원자적 상태 전이) 적용
    - 자정 일일 로그 선생성 스케줄러 및 1분 주기 알림/Snooze/`MISSED` 일괄 전환 스케줄러 구현
    - 스케줄러 상태 전이 및 보호자 알림 대상 추출 단위 테스트 통과

- [ ] `TASK-P04-DEV-03` 프로필별 월간 복약 캘린더 및 복약 순응도(Adherence Rate) 통계 리포트 API 구현
  - 우선순위: P2
  - Phase: 04
  - 담당: DEV
  - 선행 조건: `TASK-P03-DEV-04`
  - 목표: 기간별(주간/월간) 일자별 복약 달성 현황(캘린더 요약)과 약물별·전체 복약 순응도(`TAKEN / 전체 대상 로그` 비율, `MISSED`/`SKIPPED` 집계) 통계 API를 구현한다.
  - 완료 기준(DoD):
    - 월간 복약 캘린더 요약 조회(`GET /api/v1/profiles/{profileId}/intake-logs/calendar?year=...&month=...`) API 구현
    - 기간별 복약 순응도 통계 리포트(`GET /api/v1/profiles/{profileId}/statistics/adherence?startDate=...&endDate=...`) API 구현
    - 통계 집계 쿼리 정확성 단위 테스트 통과

---

### [QA / DevOps]

- [ ] `TASK-P02-QA-01` 인증(JWT/OAuth2) 및 다중 프로필·공유 권한(RBAC) 통합 테스트 검증
  - 우선순위: P1
  - Phase: 02
  - 담당: QA_DEVOPS
  - 선행 조건: `TASK-P02-DEV-02`, `TASK-P02-DEV-04`
  - 목표: 회원 인증 플로우와 프로필 소유자(`OWNER`), 편집 보호자(`CAREGIVER_EDITOR`), 열람 전용 보호자(`VIEWER`), 제3자(무권한) 간의 접근 제어 보안 요구사항을 검증한다.
  - 완료 기준(DoD):
    - 회원가입 -> 로그인 -> 토큰 갱신 -> 프로필 생성 -> 초대 코드 발급/수락 전체 시나리오 통합 테스트 작성 및 통과
    - `VIEWER` 권한 사용자의 약물/스케줄 수정 시도 및 타인 프로필 접근 시 `403 FORBIDDEN` 차단 검증 완료

- [ ] `TASK-P03-QA-01` 식약처 공공데이터 Mock 격리, 하이브리드 스케줄 및 복약 체크·수량 증감 통합 테스트 검증
  - 우선순위: P1
  - Phase: 03
  - 담당: QA_DEVOPS
  - 선행 조건: `TASK-P03-DEV-04`
  - 목표: 외부 공공데이터 API 장애/타임아웃 격리 동작과 하이브리드 스케줄 시각 산출, 복약 완료/취소 시 잔여 수량 차감·복원 정합성을 통합 검증한다.
  - 완료 기준(DoD):
    - 식약처 OpenAPI 정상 응답 캐싱 및 외부 API 오류 시 캐시 폴백/예외 응답 검증 완료
    - `TIME_SLOT`(식전/식후), `EXACT_TIME`, `INTERVAL_HOURS` 스케줄 생성 및 일일 `IntakeLog` 상태 전이(`PENDING` -> `SNOOZED` -> `TAKEN` -> 롤백) 통합 테스트 전체 통과

- [ ] `TASK-P04-QA-01` 미복용(`MISSED`) 자동 전환·Snooze 스케줄러 및 전체 사용자 플로우 E2E 회귀 검증
  - 우선순위: P1
  - Phase: 04
  - 담당: QA_DEVOPS
  - 선행 조건: `TASK-P04-DEV-02`, `TASK-P04-DEV-03`
  - 목표: 스케줄러의 미복용 자동 판정 및 보호자 케어 알림 발송, 통계 집계 정확성, 그리고 Phase 01~04 전체 기능의 회귀 테스트를 수행한다.
  - 완료 기준(DoD):
    - 유예 시간(`missedThresholdMinutes`) 경과 시 `MISSED` 상태 전환 및 `receiveMissedAlert = true` 보호자 대상 알림 트리거 검증 완료
    - 월간 캘린더 및 복약 순응도 통계 수치 정합성 검증 완료
    - 전체 테스트 스위트(`./gradlew test`) 100% 통과 및 검증 보고서 기록 완료

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P01-QA-01` 로컬 개발 인프라(`docker-compose.yml`) 구성, Gradle 테스트 환경 점검 및 CI 파이프라인 구축 (완료일: 2026-11-09)
  - 핵심 결과: PostgreSQL 18 + Redis 7 기반 `docker-compose.yml` 구성, Java 25 / Gradle 기반 GitHub Actions CI 워크플로(`.github/workflows/ci.yml`) 작성, `build.gradle.kts` 테스트 로깅 강화 및 전체 `WebApplicationContext` 기반 통합 QA 테스트(`PhillLogBackApplicationTests`) 보강을 완료함.
  - 검증 범위: `docker compose --env-file .env.example config` 정합성 검증 완료 및 `SPRING_PROFILES_ACTIVE=test` 격리 환경에서 `./gradlew clean test check --no-daemon` 성공, JUnit 5 테스트 4개 클래스 11개 케이스 전체 통과(통과 11, 실패 0, 건너뜀 0) 확인 완료 (로컬 Docker 데몬 미실행으로 실 컨테이너 기동 및 원격 GitHub Actions 러너 실행은 미실행).
  - 원문 링크: [TASKS_PHASE_01.md](archive/TASKS_PHASE_01.md)

- [x] `TASK-P01-DEV-01` Spring Boot 4.1.2 + Java 25 백엔드 프로젝트 빌드 검증 및 기본 개발 환경 구성 (완료일: 2026-11-09)
  - 핵심 결과: `.gitignore` 보안 강화, `.env.example` 및 `application.yaml`(PostgreSQL 18/Redis 및 `test` 프로파일 H2 PostgreSQL 호환 모드) 설정, 공통 모듈(`BaseTimeEntity`, `ApiResponse<T>`, `PageResponse<T>`, 23개 `ErrorCode`, `BusinessException`, `GlobalExceptionHandler`) 및 헬스체크 API(`GET /api/health`)를 구현함.
  - 검증 범위: `./gradlew clean build` 성공 및 JUnit 5 단위 테스트 9개 전체 통과(통과 9, 실패 0, 건너뜀 0) 확인 완료 (Docker 컨테이너 실연동은 `TASK-P01-QA-01` 대상).
  - 원문 링크: [TASKS_PHASE_01.md](archive/TASKS_PHASE_01.md)

- [x] `TASK-P02-PM-01` 전체 도메인 REST API 상세 명세서(`API_SPEC.md`) 작성 (완료일: 2026-11-09)
  - 핵심 결과: 공통 응답(`ApiResponse<T>`), 페이징(`PageResponse<T>`), 23개 표준 `ErrorCode` 및 전체 도메인 36개 REST API 엔드포인트의 URI·권한·Request/Response JSON 스키마를 [API_SPEC.md](../docs/API_SPEC.md)에 정의 완료함.
  - 검증 범위: 문서 정합성, 36개 엔드포인트 및 에러 코드 포함 여부, UTF-8 인코딩 검증 완료 (실제 컨트롤러/통합 테스트는 후속 DEV/QA 작업 대상).
  - 원문 링크: [TASKS_PHASE_02.md](archive/TASKS_PHASE_02.md)

- [x] `TASK-P01-PM-01` 필로그 도메인 상세 요구사항 정의서(SRS) 및 ERD 명세 작성 (완료일: 2026-11-09)
  - 핵심 결과: `com.phillog` 패키지 구조, 7개 핵심 엔티티(`User`, `Profile`, `ProfileShare`, `DrugCache`, `Medication`, `IntakeSchedule`, `IntakeLog`) 상세 스키마, Mermaid ERD, 하이브리드 스케줄/Snooze/미복용 비즈니스 규칙 및 인덱스를 [SRS.md](../docs/SRS.md)에 정의 완료함.
  - 검증 범위: 문서 정합성, 7개 엔티티 및 ERD 포함 여부, UTF-8 인코딩 검증 완료 (코드/DB 실행 검증은 후속 DEV 작업 대상).
  - 원문 링크: [TASKS_PHASE_01.md](archive/TASKS_PHASE_01.md)

---

## 4. Phase Archives (Phase별 보관 목록)

- [Phase 01 완료 보관 기록 (TASKS_PHASE_01.md)](archive/TASKS_PHASE_01.md)
- [Phase 02 완료 보관 기록 (TASKS_PHASE_02.md)](archive/TASKS_PHASE_02.md)
