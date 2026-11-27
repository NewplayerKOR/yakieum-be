# 약이음 (yakieum) - 백엔드 시스템

> **복약 여부를 혼동하는 현대인, 영유아 부모, 고령자 간병인을 위한 복용 알림, 원터치 복약 체크, 다중 프로필 관리 및 의약품 정보 서비스**

---

## 1. 프로젝트 개요 (Overview)

현대인의 불규칙한 생활 습관, 만성질환자의 다약제 복용(Polypharmacy), 영유아 및 고령 환자의 복약 관리 어려움으로 인해 *"내가 약을 먹었나, 안 먹었나?"* 하는 복약 혼선이 빈번하게 발생합니다.

**약이음(yakieum)**은 직관적인 원터치 복약 체크, 3단계 상태 관리(복용/건너뜀/Snooze 재알림), 가족 및 간병인을 위한 다중 프로필 공유, 그리고 공공데이터(식약처 의약품 제품 허가정보·e약은요·DUR) 기반의 의약품 상세·안전성 정보를 제공하여 안전하고 지속 가능한 복약 루틴을 지원합니다.

---

## 2. 핵심 타깃 사용자 (Personas)

1. **만성질환자 및 일반 복용자**: 규칙적인 복용이 필수적이나 일상에 치여 복약 시간을 놓치거나 중복 복용을 우려하는 사용자.
2. **영유아 부모**: 아이가 감기, 비염 등으로 여러 종류의 처방약을 시간대별로 복용해야 할 때, 부부가 함께 복약 기록을 공유하고 추적하고자 하는 부모.
3. **고령자 간병인 및 자녀**: 스마트폰 조작이 어려운 부모님의 약 복용 여부를 원격으로 확인하고, 미복용 시 알림을 받아 케어하고자 하는 보호자.

---

## 3. 핵심 기술 스택 (Tech Stack)

| 구분 | 기술 스택 | 설명 |
|---|---|---|
| **Language / Runtime** | **Java 25 (LTS)** | Virtual Threads & Structured Concurrency 기반 고효율 비동기 I/O |
| **Framework** | **Spring Boot 4.1.x** | Spring Framework 7, Jakarta EE 11 기반 모던 엔터프라이즈 프레임워크 |
| **ORM / Data Access** | **Spring Data JPA, Hibernate 7.4.x+** | 최신 보안 취약점 패치 반영, QueryDSL 대신 Spring Data 표준(Specification/@Query) 활용 |
| **Database** | **PostgreSQL 18+** | 정규화된 복약 데이터 및 JSONB 의약품 메타데이터 저장 |
| **Cache & Queue** | **Redis** | Web Push 알림 발송 큐, 분산 락, 토큰 관리 |
| **Build Tool** | **Gradle (Kotlin DSL)** | `build.gradle.kts` 기반 타입 안전한 빌드 스크립트 |
| **Client Target** | **PWA 기반 반응형 웹** | 데스크톱/모바일 동시 대응 및 Web Push API 연동 |

---

## 4. 시스템 아키텍처 및 핵심 도메인 모델

```
[ User (회원) ]
      │ 1:N
[ Profile (복용 대상자 프로필) ] ──── 1:N ──── [ ProfileShare (보호자 간 위임/초대) ]
      │ 1:N
[ IntakeSchedule (복약 스케줄 - 하이브리드) ]
      │ 1:N
[ IntakeLog (일일 복용 기록 - 복용/건너뜀/Snooze) ]
      │ N:1
[ Medication (처방/복용 의약품) ] ──── N:1 ──── [ DrugCache / DrugDurCache (식약처 허가·e약은요·DUR 캐시) ]
```

### 도메인 특징
1. **하이브리드 스케줄링**: '아침/점심/저녁/취침전' 고정 슬롯과 특정 시각(HH:mm) 및 N시간 간격을 유연하게 결합.
2. **온디맨드 공공데이터 캐싱**: 식약처 제품 허가정보·e약은요·DUR API에서 사용자가 검색/선택한 의약품·안전성 데이터를 로컬 DB 및 Redis에 캐싱하여 외부 API 장애 격리.
3. **다중 프로필 & 보호자 위임**: 계정 없는 피보호자(유아, 노인)를 프로필로 등록하고 초대 코드를 통해 여러 보호자가 공동 관리.
4. **Web Push & 미복용 케어**: 알림 후 일정 시간 미응답 시 'MISSED' 자동 판정 및 보호자에게 미복용 알림 발송.

---

## 5. 단계별 로드맵 (Roadmap)

- **Phase 01: 프로젝트 초기화 및 기반 구축 (완료)**
  - 도메인 상세 요구사항 정의서(SRS) 및 ERD 명세 작성 (`TASK-P01-PM-01`)
  - Spring Initializr 기반 프로젝트 배치 및 기본 빌드/실행 환경 구성 (`TASK-P01-DEV-01`)
  - 핵심 7개 엔티티 및 PostgreSQL 18 DDL 매핑 (`TASK-P01-DEV-02`)
  - 로컬 컨테이너(`docker-compose.yml`), 테스트 환경 점검 및 CI 파이프라인 구축 (`TASK-P01-QA-01`)
- **Phase 02: 인증 및 다중 프로필·공유 관리 (완료)**
  - 전체 도메인 REST API 상세 명세서(`API_SPEC.md`) 작성 (`TASK-P02-PM-01`)
  - JWT/Redis 이메일 인증 및 카카오/구글 OAuth2 소셜 로그인 (`TASK-P02-DEV-01`, `TASK-P02-DEV-02`)
  - 다중 프로필 CRUD 및 보호자 공유 초대코드·권한 관리 (`TASK-P02-DEV-03`, `TASK-P02-DEV-04`, `TASK-P02-QA-01`)
- **Phase 03: 공공데이터 의약품 및 복약 스케줄·체크 (완료)**
  - 식약처 e약은요 온디맨드 검색 및 `DrugCache`(JSONB) 캐싱 (`TASK-P03-DEV-01`)
  - 복용 약물 관리, 하이브리드 스케줄링 및 3단계 일일 복약 체크/Snooze (`TASK-P03-DEV-02` ~ `TASK-P03-QA-01`)
- **Phase 04: Web Push 알림, 미복용 스케줄러 및 복약 통계 (완료)**
  - PWA Web Push 구독 및 Java 25 Virtual Threads 비동기 발송 (`TASK-P04-DEV-01`)
  - Redis 분산 락 기반 자정 선생성·정시/Snooze 알림·미복용(`MISSED`) 자동 판정 및 보호자 케어 알림 스케줄러 (`TASK-P04-DEV-02`)
  - 월간 복약 캘린더·순응도 통계 리포트, 전체 E2E 회귀 검증 및 릴리스 반영 (`TASK-P04-DEV-03`, `TASK-P04-QA-01`, `TASK-P04-PM-01`)
- **Phase 05: 의약품 제품 허가정보 · DUR 안전성 검증 확장 (완료)**
  - `Profile.pregnantOrNursing` 임부금기 정밀 판정 및 식약처 제품 허가정보(`DrugPrdtPrmsnInfoService08`)·DUR(`DURPrdlstInfoService03`) 하이브리드 연동 (`TASK-P05-PM-01`, `TASK-P05-DEV-01`, `TASK-P05-DEV-02`)
  - 검색 필터(`etcOtc`, `includeCanceled`), `Medication` 교차 경고 연동, 다건 `dur-check` API 및 기존 DB DDL·비표준 게이트웨이 JSON 방어 보완 (`TASK-P05-DEV-03` ~ `TASK-P05-DEV-05`)
  - 실 OpenAPI 스모크·E2E 회귀 검증(`43개 테스트 클래스 / 182개 케이스`), `FEATURES.md`·프론트엔드 문서 최종 릴리스 반영 (`TASK-P05-QA-01`, `TASK-P05-PM-02`)
- **Phase 06: 약물 그룹화 · 그룹/묶음 Web Push 알림 · 일괄 스케줄 등록 (완료)**
  - `Medication.groupName` 그룹화·`""` 그룹 해제·`?groupName=` 필터(DUR 교차 경고 전체 활성 풀 유지)·고유 그룹 목록(`GET .../medications/groups`) 및 스케줄/체크리스트/통계 응답 전파 (`TASK-P06-PM-01`, `TASK-P06-DEV-01`)
  - 정시/Snooze/보호자 미복용 3종 Web Push `"[그룹명 · 약품명]"` 문구 및 동시간대 프로필+그룹 묶음 발송(`sw.js` 호환 페이로드 유지), 복수 시간대 `/schedules/batch` 단일 트랜잭션 일괄 등록 (`TASK-P06-DEV-02`, `TASK-P06-DEV-03`)
  - 통합 E2E 회귀 검증(`44개 테스트 클래스 / 200개 케이스`)·기존 PostgreSQL `ddl-auto: update` 무손실 기동 검증, `FEATURES.md` 및 프론트엔드 전달 문서(`BACKEND_RECOMMENDATIONS.md` 완료 전환 포함) 최종 동기화 (`TASK-P06-QA-01`, `TASK-P06-PM-02`)
- **Phase 07: 오프라인·서버 장애 가용성 및 식약처 외부 OpenAPI 3단계 선택적 조회·병렬화 (완료)**
  - `JdkClientHttpRequestFactory`(HTTP/2 Keep-Alive 커넥션 풀, `connect 2000ms / read 3500ms`) 전환, `MfdsDurClient` 8종 Virtual Threads 완전 병렬화·`numOfRows` 차등 경량화(`100` vs `10`) 및 부분 폴백 구현 (`TASK-P07-PM-01`, `TASK-P07-DEV-01`)
  - 의약품 3단계 선택적 조회(Tier 1 검색 요약·이미지 선캐싱 → Tier 2 `dur-check`/등록 경량·다건 병렬화 → Tier 3 상세 본문 지연 로드) 및 만료 캐시 Stale-While-Revalidate(SWR) 구현 (`TASK-P07-DEV-02`)
  - Graceful Shutdown(`20s`), Redis 단기 타임아웃(`500ms/1000ms`) 가드, 오프라인 복약 체크 큐(`Option 2-B`) 재전송 호환 검증, 통합 E2E(`45개 테스트 클래스 / 212개 케이스`)·실서버 스모크 검증 및 문서 최종 동기화 (`TASK-P07-DEV-03`, `TASK-P07-QA-01`, `TASK-P07-PM-02`)
- **Phase 08: 계정 라이프사이클 완성 · 일괄 복약 체크 · 가족 대리 복약 완료 실시간 알림 (완료)**
  - `LOCAL` 계정 비밀번호 변경(`PATCH /api/v1/users/me/password`, 기존 Redis Refresh Token 폐기), 회원탈퇴(`DELETE /api/v1/users/me`, 옵션 A Hard Delete + 타인 프로필 `checkedByUser = NULL` 이력 보존 및 소유 데이터 연쇄 삭제) 및 25개 표준 `ErrorCode` 카탈로그 확장 (`TASK-P08-PM-01`, `TASK-P08-DEV-01`)
  - 다건 일괄 복약 상태 체크(`PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status`, 1~30건 원자적 트랜잭션 및 기 동일 상태 `alreadyUpdated = true` 멱등 건너뜀) 및 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT` 비동기 Web Push) 구현 (`TASK-P08-DEV-02`)
  - 통합 E2E 회귀 검증(`46개 테스트 클래스 / 227개 케이스`)·로컬 PostgreSQL 18/Redis 실서버 스모크 검증, `FEATURES.md` 및 프론트엔드 전달 문서(`BACKEND_RECOMMENDATIONS.md` 완료 전환 포함) 최종 동기화 (`TASK-P08-QA-01`, `TASK-P08-PM-02`)
- **Phase 09: 가족 돌봄·알림 인프라 고도화, 통합 대시보드 및 프로덕션 운영·보안 기반 (완료)**
  - 방해 금지 시간(Quiet Hours)·알림 유형별 세부 수신 설정(`GET`/`PATCH /api/v1/notifications/preferences`), 인앱 알림 이력함(`NotificationLog` 저장·조회·읽음·`03:00 KST` 30일 정리 스케줄러·회원탈퇴 연동), 가족 전체 오늘 복약 통합 대시보드(`GET /api/v1/dashboard/today`) 및 26개 표준 `ErrorCode` 확장 구현 (`TASK-P09-PM-01`, `TASK-P09-DEV-01`, `TASK-P09-DEV-02`)
  - `DrugService` 4종 책임 분해·외부 API 트랜잭션 분리·SWR 동시성 제어, `AFTER_COMMIT` Web Push/Refresh Token 사이드이펙트 분리·자정 배치 N+1 제거·`pg_trgm` GIN 인덱스, 환경변수 CORS·Access Token 즉시 무효화·핵심 API `429` Rate Limiting 구현 (`TASK-P09-DEV-03` ~ `TASK-P09-DEV-05`)
  - 통합 E2E 회귀(`60개 테스트 클래스 / 279개 케이스`), Flyway(`V1`~`V2`)·Actuator/Micrometer Prometheus 관측성, 멀티스테이지 `Dockerfile` 및 CI JaCoCo(`Line 91.93%`)·Checkstyle(0건) 품질 게이트 구축 및 릴리스 문서 최종 동기화 (`TASK-P09-QA-01` ~ `TASK-P09-QA-03`, `TASK-P09-PM-02`)
- **Phase 10: 실생활 복약 관리 심화 — PRN·리필·이상반응 (완료)**
  - Flyway `V3__phase10_prn_refill_symptom.sql`, `Medication` PRN/소진예측 필드 및 30개 표준 `ErrorCode` 확장, 필요시 복용(`PrnIntakeLog` CRUD·최소 간격/1일 최대 횟수 안전 가드 `409`/`force=true`·수량 차감/복원·`CAREGIVER_TAKEN_ALERT`) 구현 (`TASK-P10-PM-01`, `TASK-P10-DEV-01`)
  - 약물 재처방·리필(`MedicationRefillLog`), 활성 스케줄 기반 소진 예정일(D-Day) 예측(`MedicationDepletionCalculator`)·`09:00 KST` `LOW_STOCK_ALERT` 스케줄러, 복약 이상반응·증상 메모(`SymptomLog` CRUD·JSONB) 및 `UserService.withdrawMe()` Phase 10 FK 연쇄 정리 구현 (`TASK-P10-DEV-02`, `TASK-P10-DEV-03`)
  - 통합 E2E 회귀(`66개 테스트 클래스 / 299개 케이스`, Checkstyle 0건, JaCoCo Line `92.15%`)·로컬 PostgreSQL 18 Flyway `V3` `prod`(`ddl-auto: validate`) 실서버 라이브 스모크 검증 및 릴리스 문서 최종 동기화 (`TASK-P10-QA-01`, `TASK-P10-PM-02`)
- **Phase 11: 진료·약국 리포트, 행동 인사이트 & 데이터 내보내기 (완료)**
  - 병원·약국 제출용 통합 복약 요약 리포트(`GET .../reports/medical-summary`, 활성 약물·교차 DUR 중복 제거·정기 순응도·PRN 요약·최근 이상반응 최대 50건), 복약 스트릭·시간대별 취약 패턴 인사이트(`GET .../statistics/insights`) 및 복약 이력 CSV/JSON 백업 내보내기(`GET .../intake-logs/export`, UTF-8 BOM·CSV Injection 6종 방어·RFC 4180)를 DB 스키마 변경 없이 구현 (`TASK-P11-PM-01`, `TASK-P11-DEV-01`, `TASK-P11-DEV-02`)
  - 통합 E2E 회귀(`70개 테스트 클래스 / 315개 케이스`, Checkstyle 0건, JaCoCo Line `92.18%`)·로컬 PostgreSQL 18/Redis `prod` 실서버 스모크 검증 및 릴리스 문서 최종 동기화 (`TASK-P11-QA-01`, `TASK-P11-PM-02`)
- **Phase 12: 외부 연동 & 계정 복구 확장 (완료)**
  - 식약처 낱알 식별 검색(`GET /api/v1/drugs/identify`, `Mock`/실 OpenAPI 어댑터 + Redis 6h Fail-Open 캐시), 이메일 기반 비밀번호 찾기/재설정(`POST /api/v1/auth/password-reset/request`·`confirm`, Redis 15분 1회용 토큰·계정 열거 방지·`Mock`/`SMTP` 어댑터·IP Rate Limit `429`·기존 세션 즉시 `401` 무효화), 처방전·약봉투 OCR 초안 생성(`POST /api/v1/profiles/{profileId}/medications/ocr-draft`, 10MB·MIME 검증·디스크/DB 무저장 메모리 분석·`Mock`/Vision 어댑터 + 식약처 매칭·DUR 자동 점검) 및 33개 표준 `ErrorCode` 확장을 DB 스키마 변경 없이 구현 (`TASK-P12-PM-01`, `TASK-P12-DEV-01` ~ `TASK-P12-DEV-03`)
  - 통합 E2E 회귀(`75개 테스트 클래스 / 337개 케이스`, Checkstyle 0건, JaCoCo Line `90.32%`)·로컬 PostgreSQL 18/Redis 7 `prod`(`ddl-auto: validate`) 실서버 스모크 검증 및 F1~F12 마스터 로드맵 릴리스 문서 최종 동기화 (`TASK-P12-QA-01`, `TASK-P12-PM-02`)
- **Phase 13: OCR 약물명 정규화 매칭 & 외용제 투여경로·단위 확장 (완료)**
  - 프론트엔드 권장 사항([BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md) 6~7절) 수용: OCR 추출 약물명 특수문자(`_`, `-`, `/` 등) 정규화 및 3단계 폴백 식약처 매칭, Flyway `V4` 기반 `AdministrationRoute`(6종)·`DosageUnit`(`APPLY`, `GRAM` 추가 총 10종) 하위 호환 확장·5종 응답 DTO 전파 및 비경구 약물 Web Push `"사용"` 문구 맥락화 구현 (`TASK-P13-PM-01`, `TASK-P13-DEV-01`, `TASK-P13-DEV-02`)
  - 통합 E2E 회귀(`80개 테스트 클래스 / 352개 케이스`, Checkstyle 0건, JaCoCo Line `90.07%`)·로컬 PostgreSQL 18 Flyway `V1`~`V4` `prod`(`ddl-auto: validate`) 실서버 스모크 검증 및 프론트엔드 전달 문서(`BACKEND_RECOMMENDATIONS.md` 6~7절 완료 전환 포함) 최종 동기화 (`TASK-P13-QA-01`, `TASK-P13-PM-02`)
- **Phase 14: 식약처 낱알식별 `Service03` 로컬 카탈로그 동기화 및 SQL 검색 전환 (완료)**
  - 식약처 `MdcinGrnIdntfcInfoService03` 동적 경로 해석(`MfdsPillIdentificationClient`), Flyway `V5__phase14_pill_identification_catalog.sql`(`pill_identification_items` + `pg_trgm` GIN 인덱스 5종), Java 25 Virtual Threads + `Semaphore` 병렬 마스터 수집·배치 Upsert(`PillIdentificationSyncService`, Redis 분산 락·기동 시 비동기 적재·매일 `04:00 KST` 갱신) 및 실연동 모드 로컬 DB SQL 기반 4종 외형 조건 정밀 검색 전환 구현 (`TASK-P14-DEV-01`, `TASK-P14-DEV-02`)
  - 통합 E2E 회귀(`84개 테스트 클래스 / 366개 케이스`, Checkstyle 0건, JaCoCo Line `90.34%`)·로컬 PostgreSQL 18 Flyway `V1`~`V5` `prod`(`ddl-auto: validate`) 실 식약처 25,502건 동기화·검색 라이브 스모크 검증 및 `SRS.md`/`API_SPEC.md` v1.10.0·프론트엔드 전달 문서 최종 동기화 (`TASK-P14-QA-01`, `TASK-P14-PM-01`)
- **Phase 15: GCP Cloud Run · Neon PostgreSQL · Upstash Redis 실 운영 배포 및 E2E 검증 (완료)**
  - `PORT`·`forward-headers-strategy`·서버리스 HikariCP·`REDIS_SSL_ENABLED`·`Dockerfile` 정비, GitHub Actions Cloud Run CD 워크플로우(`.github/workflows/deploy-cloudrun.yml`), 운영 구축 가이드(`.md/docs/DEPLOYMENT_GUIDE.md`), Neon 낱알 카탈로그 25,502건 적재 및 실 운영 E2E 보안·CORS·인증·검색 스모크 검증 완료 (`TASK-P15-DEV-01`, `TASK-P15-OPS-01`, `TASK-P15-QA-01`)
- **Phase 16: `약이음 (yakieum)` Tier 3 전면 리브랜딩 (완료)**
  - 서비스명을 `약이음 (yakieum)`으로 전면 전환: Java 패키지 `com.yakieum` 전체 파일 이전·`YakieumBackApplication`/`yakieum-back`, `yakieum.*` 설정/메트릭, Docker/DB(`yakieum`)·CI/CD 워크플로우·배포 가이드, 대외 노출 문자열(`/api/health` `yakieum-back`, 초대코드 `YI-XXXX-XXXX`, 내보내기 파일명 `yakieum-intake-...`, 메일·OAuth2 기본 닉네임) 전환 (`TASK-P16-PM-01`, `TASK-P16-DEV-01`, `TASK-P16-DEV-02`)
  - 코드·설정·워크플로우·배포 가이드 365개 파일 잔존 구 브랜드 0건 감사, 전체 회귀 검증(`85개 테스트 클래스 / 370개 케이스`, Checkstyle 0건, JaCoCo Line `90.70%` / QA `90.77%`, `yakieum-back-0.0.1-SNAPSHOT.jar`), 로컬 PostgreSQL 18 신규 `yakieum` DB + Redis 7 `prod`(`ddl-auto: validate`) Flyway `V1`~`V5` 실서버 스모크 검증 및 백엔드·프론트엔드 활성 문서 v2.0.0 최종 동기화 완료 (`TASK-P16-QA-01`, `TASK-P16-PM-02`)
- **Phase 17: 서버리스 알림 파이프라인 정상화 · Redis Smart Gate · Web Push `AES128GCM` 표준화 (완료)**
  - GCP Cloud Scheduler 무료 3 Job 연동 내부 HTTP 트리거 3종(`/api/internal/scheduler/{tick,daily-maintenance,low-stock}`, `X-Scheduler-Secret` `MessageDigest.isEqual` Fail-Closed `403`), Upstash Redis Smart Gate(`yakieum:scheduler:next-due-epoch-sec`, 유휴 Zero-DB·Fail-Open·`AFTER_COMMIT` 무효화), `schedule.alarmEnabled=true AND active=true` 정시 알림 필터, `VapidWebPushSender` RFC 8291 `Encoding.AES128GCM`·`Urgency: HIGH`·4xx/5xx 300자 요약 로깅, `WebPushEventListener` Cloud Run 제한 시간 대기(`8000`ms), `POST /api/v1/notifications/test` 즉시 진단 API(계정별 분당 5회 Rate Limit) 및 `DEPLOYMENT_GUIDE.md` Step 11 구현 (`TASK-P17-PM-01`, `TASK-P17-DEV-01`, `TASK-P17-DEV-02`)
  - 전체 회귀(`95개 클래스 / 421개 테스트`, Checkstyle 0건, JaCoCo Line `91.38%` / QA `91.41%`), 로컬 PostgreSQL 18 + Redis 7 + 실 `VapidWebPushSender` `prod` 실기동 스모크 47/47 통과 및 활성 문서 최종 동기화 완료 (`TASK-P17-QA-01`, `TASK-P17-PM-02`)
- **Phase 18: 운영 Mail Sender 하드닝 · Cloudflare R2 프로필 아바타 이미지 및 Flyway `V6` (완료)**
  - 운영 SMTP 타임아웃 3종(5,000ms)·STARTTLS 필수·`management.health.mail.enabled=false`, `/reset-password` 기본 링크 교정, UTF-8 HTML+Plain-Text 멀티파트(`HtmlUtils.htmlEscape`·발신자 표시명 `"약이음"`·기동 Fail-Fast·수신자 마스킹), 발송 실패 시 Redis 고아 토큰 삭제 및 `DEPLOYMENT_GUIDE.md` Step 12(Resend 기준·Brevo/Gmail 호환) 구현 (`TASK-P18-PM-01`, `TASK-P18-DEV-01`)
  - Cloudflare R2 Storage(`AWS SDK v2 s3` + `url-connection-client`), Flyway `V6__phase18_profile_image.sql`, `ProfileImageProcessor`(5MB·매직 바이트·`512×512`px 축소·EXIF 제거·알파 PNG 보존), `POST`/`DELETE /api/v1/profiles/{profileId}/image`(분당 10회 Rate Limit), `ErrorCode` 2종 추가(총 35개), DTO 3종 `profileImageUrl` 전파, 교체·삭제·프로필 삭제·회원탈퇴 `AFTER_COMMIT` R2 연쇄 정리 및 `DEPLOYMENT_GUIDE.md` Step 13 구현 (`TASK-P18-DEV-02`)
  - 전체 회귀(`95개 클래스 / 421개 테스트`, Checkstyle 0건, JaCoCo Line `91.38%`, `bootJar` `94.70 MB`), 기존 `yakieum` DB(`V5`→`V6`)·신규 클린 DB(`V1`~`V6`) `prod` 실기동 스모크 57/57 통과 및 백엔드·프론트엔드 활성 문서 v2.2.0 최종 동기화 완료 (`TASK-P18-QA-01`, `TASK-P18-PM-02`)
- **Phase 19: Cloud Run `/secrets/.env[.properties]` SMTP 바인딩 핫픽스 및 키 정합성 자동 감시 (완료)**
  - `application.yaml` `spring.mail.{host,port,username,password}` `${SPRING_MAIL_*}` 브리지 4종 추가, Cloud Run `.properties` 파일 import 회귀 테스트(`SmtpMailPropertiesImportIntegrationTest`) 및 `.env.prod.example` ↔ `application.yaml` 79개 키 브리지·ASCII 정합성 감시 테스트(`EnvProdExampleBindingConsistencyTest`) 신설, `97개 클래스 / 427개 테스트` 회귀 및 파일 import 단독 `prod` 실기동 스모크 19/19 통과 (`TASK-P19-PM-01`, `TASK-P19-DEV-01`, `TASK-P19-QA-01`)
- **Phase 20: 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 도입 (완료)**
  - 무분별한 계정 생성·타인 이메일 선점 방지를 위한 가입 전 Redis 전용 Zero-DB 6자리 OTP 선인증(`POST /api/v1/auth/signup/email-verification/{request,confirm}`), 기가입 이메일 `409 USER_EMAIL_DUPLICATED` 사전 차단(로그인/비밀번호 찾기 유도), 60초 쿨다운·KST 일일 10회·5회 오입력 폐기, SMTP 실패 시 Redis 키 롤백(`502 AUTH_EMAIL_SEND_FAILED`), `ErrorCode` 4종 추가(총 39개), 1회용 `emailVerificationToken` `GETDEL` 바인딩(`prod` 기본 `required=true`), 기존 Resend SMTP 설정 자동 폴백 및 IP Rate Limit(`/request` 5/분·`/confirm` 10/분) 구현 (`TASK-P20-PM-01`, `TASK-P20-DEV-01`)
  - 전체 회귀(`101개 클래스 / 450개 테스트`, Checkstyle 0건, JaCoCo Line `91.39%` / QA `91.41%`, `bootJar` `94.73 MB`), Cloud Run 동등 `.properties` 파일 import 격리 `prod` 루프백 SMTP 실기동 스모크 14개 시나리오 44/44 통과 및 백엔드·프론트엔드 활성 문서 v2.3.0 최종 동기화 완료 (`TASK-P20-QA-01`, `TASK-P20-PM-02`)

---

## 6. 개발 및 실행 가이드 (Getting Started)

### 요구 사양
- JDK 25 이상
- Docker & Docker Compose (PostgreSQL 18 + Redis 7 로컬 컨테이너 구동용)

### 주요 명령어
```bash
# 로컬 인프라(PostgreSQL 18 + Redis 7) 컨테이너 실행
docker compose --env-file .env.example up -d

# 프로젝트 빌드
./gradlew build

# 단위 및 통합 테스트 + 정적 분석(Checkstyle) + 커버리지(JaCoCo) 실행
./gradlew clean check jacocoTestReport --no-daemon

# 프로덕션 멀티스테이지 Docker 이미지 빌드
docker build -t yakieum-back:latest .

# 로컬 개발 서버 실행
./gradlew bootRun
```

### 운영 DB 마이그레이션(Flyway) 및 관측성(Actuator · Micrometer)
- **Flyway 마이그레이션 (`src/main/resources/db/migration/`)**:
  - `V1__init.sql` (기준 10개 테이블 스키마), `V2__add_drug_caches_pg_trgm_index.sql` (`pg_trgm` 확장·GIN 인덱스 2종), `V3__phase10_prn_refill_symptom.sql` (PRN·리필·이상반응 테이블 및 컬럼), `V4__phase13_medication_administration_route.sql` (투여경로 컬럼), `V5__phase14_pill_identification_catalog.sql` (`pill_identification_items` 및 `pg_trgm` GIN 인덱스 5종), `V6__phase18_profile_image.sql` (`profiles.profile_image_key`·`profile_image_url` 컬럼)을 `prod` 프로파일(`ddl-auto: validate`) 기동 전 자동 적용합니다.
  - 기존 스키마가 이미 존재하는 DB 호환을 위해 `spring.flyway.baseline-on-migrate=true`(`baseline-version=1`)가 기본 활성화되어 있습니다. (`test` 프로파일 H2에서는 비활성화)
- **Spring Boot Actuator & Prometheus 메트릭**:
  - `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`: 컨테이너 헬스 프로브 허용(DB/Redis 상태 점검; `prod` 기본 상세 숨김 `ACTUATOR_HEALTH_SHOW_DETAILS=never`).
  - `/actuator/metrics`, `/actuator/prometheus`: `ACTUATOR_ALLOWED_CIDRS`(기본 루프백 및 RFC 1918 사설망 대역) 내부망 IP에서만 접근 허용, 외부 공인 IP 차단.
  - 핵심 관측 메트릭: `hikaricp.connections.*`, `yakieum.mfds.api.duration`(식약처 OpenAPI 응답 지연), `yakieum.drug.swr.requests` / `yakieum.drug.swr.inflight` / `yakieum.drug.swr.permits.available`(SWR 히트·중복제거·동시성 제어).

### 거버넌스 및 규칙
- 모든 작업 규칙과 라이프사이클은 [.md/root/AGENTS.md](.md/root/AGENTS.md)를 따릅니다.
- 활성 작업 및 진행 상황은 [.md/root/TASKS.md](.md/root/TASKS.md)에서 단일 소스로 관리됩니다.
- 각 역할별 책임:
  - PM: [.md/roles/PM.md](.md/roles/PM.md)
  - DEV: [.md/roles/DEV.md](.md/roles/DEV.md)
  - QA_DEVOPS: [.md/roles/QA_DEVOPS.md](.md/roles/QA_DEVOPS.md)
