# Phase 14 완료 보관 기록 (TASKS_PHASE_14.md)

본 문서는 Phase 14(식약처 낱알식별 `MdcinGrnIdntfcInfoService03` 로컬 카탈로그 동기화 및 SQL 검색 전환) 완료 작업의 원문 기록을 보관한다.

---

- [x] `TASK-P14-DEV-01` 식약처 낱알식별 `MdcinGrnIdntfcInfoService03` 경로 동적화·환경설정 정정 및 Flyway `V5` 로컬 낱알 카탈로그 스키마 구축 (완료일: 2026-11-24)
  - **Phase**: Phase 14 | **담당**: DEV | **우선순위**: P1 | **이슈**: [#51](https://github.com/NewplayerKOR/phill-log-be/issues/51)
  - **핵심 결과**:
    - `.env.example` 및 `application.yaml`의 기본 `MFDS_PILL_ID_API_BASE_URL`을 `MdcinGrnIdntfcInfoService03`으로 갱신하고 동기화 프로퍼티(`sync-enabled`, `sync-on-startup`, `sync-cron`, `sync-page-size`, `sync-concurrency`, `sync-read-timeout-ms`)를 추가함(`test` 프로파일 동기화 비활성화 포함).
    - `MfdsPillIdentificationProperties`에 `@ConstructorBinding` 및 기존 6-인자 하위 호환 생성자를 유지하면서 동기화 설정 헬퍼를 확장함.
    - `MfdsPillIdentificationClient`에 `Service03`/`01`/풀 URL 동적 경로 해석(`resolveEndpointUrl`) 및 마스터 페이지 수집 메서드(`fetchPage`)를 구현함.
    - Flyway `V5__phase14_pill_identification_catalog.sql`(`pill_identification_items` 테이블, `uk_pill_identification_items_item_seq` 유니크 제약, B-tree 인덱스 2종 및 `LOWER(...) gin_trgm_ops` GIN 인덱스 5종), `PillIdentificationItem` JPA 엔티티, `PillIdentificationItemRepository`(`JpaSpecificationExecutor`), `PillIdentificationBatchRepository`(`JdbcTemplate` PostgreSQL `ON CONFLICT DO UPDATE` / H2 `MERGE INTO` 배치 Upsert)를 구축함.
  - **검증 범위**: `MfdsPillIdentificationClientTest` 신설 및 `.\gradlew.bat clean check --no-daemon` 전체 통과(Checkstyle `main`/`test` 0건).

- [x] `TASK-P14-DEV-02` 식약처 낱알 마스터(약 25,519건) Virtual Threads 병렬 동기화 및 로컬 DB SQL 기반 `GET /api/v1/drugs/identify` 검색 전환 (완료일: 2026-11-24)
  - **Phase**: Phase 14 | **담당**: DEV | **우선순위**: P1 | **이슈**: [#52](https://github.com/NewplayerKOR/phill-log-be/issues/52)
  - **핵심 결과**:
    - `PillIdentificationSyncService`를 구현하여 1페이지 조회 후 2..N페이지를 `Executors.newVirtualThreadPerTaskExecutor()` + `Semaphore(concurrency)`로 병렬 수집(페이지당 1회 재시도 및 부분 실패 내성), 배치 Upsert, JVM 내 `AtomicBoolean` + Redis `SET NX EX`/Lua 분산 락(장애 시 Fail-Open), 기동 시(`ApplicationReadyEvent`) 빈 카탈로그 비동기 초기 적재 및 매일 04:00 KST(`@Scheduled`) 정기 갱신을 제공함.
    - `PillIdentificationService`를 실연동 모드(`MFDS_PILL_ID_ENABLED=true`)에서 로컬 DB `Specification` 기반 대소문자 무관 부분 일치(`shape`, `color`=`colorClass1` OR `colorClass2`, `printFront`, `printBack`) + `itemName ASC, itemSeq ASC` 페이징 검색으로 전환함(기존 API 계약·Redis 6시간 Fail-Open 캐시 유지, 빈 카탈로그 시 비동기 적재 트리거 + 폴백 응답 및 캐시 미저장, Mock 모드 100% 하위 호환 유지).
  - **검증 범위**: `PillIdentificationSyncServiceTest`, `Phase14PillCatalogIntegrationTest` 신설 및 기존 `PillIdentificationServiceTest`·`Phase12*` 회귀 포함 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 **83개 클래스 / 363개 테스트 100% 통과**(Failures 0, Errors 0, Skipped 0, Checkstyle 0건, JaCoCo Line `90.41%` / Instruction `91.54%`), 수정·신규 파일 전체 UTF-8(No BOM)·CJK/치환문자 0건 확인.

- [x] `TASK-P14-QA-01` Phase 14 식약처 낱알식별 `Service03` 로컬 카탈로그 동기화·검색 및 Flyway `V5` 통합 E2E QA 검증 (완료일: 2026-11-24)
  - **Phase**: Phase 14 | **담당**: QA / DevOps | **우선순위**: P1
  - **목표**: `TASK-P14-DEV-01`~`DEV-02` 구현물을 검증하고 독립 E2E 통합 테스트(`Phase14QaEndToEndVerificationTest`), Flyway `V1`~`V5` `prod`(`ddl-auto: validate`) 및 실 식약처 `MdcinGrnIdntfcInfoService03` 동기화·검색 라이브 스모크 검증 완료 후 `FEATURES.md`를 갱신한다.
  - **완료 기준 (DoD)**:
    - `Phase14QaEndToEndVerificationTest` 신설: 4종 외형 조건 조합·`colorClass2` 매칭·빈 카탈로그 폴백·병렬 동기화 멱등 Upsert·Redis 캐시 검증.
    - `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon` 100% 통과(Checkstyle 0건), PostgreSQL 18 신규 DB(`V1`~`V5`)·기존 `phillog` DB(`V5` 증분) `prod` 기동 및 실 식약처 낱알 검색 라이브 스모크 통과 후 `FEATURES.md` 갱신.
  - **실제 결과**:
    - `src/test/java/com/phillog/domain/phase14/Phase14QaEndToEndVerificationTest.java` 신설(3개 교차 E2E 시나리오: `QA-E2E-1` 4종 조건 조합·`colorClass2` 매칭·LIKE 와일드카드 `%`/`_` 이스케이프·Redis 6시간 정규화 캐시 Hit, `QA-E2E-2` 병렬 동기화 2페이지 일시 장애 부분 실패 내성 및 재동기화 멱등 Upsert 갱신, `QA-E2E-3` 빈 카탈로그 폴백 시 Redis 캐시 미저장·외부 장애 `502`·입력 경계 `400`).
    - `.md/root/FEATURES.md` 기능 카탈로그(`F9` 식약처 `MdcinGrnIdntfcInfoService03` 로컬 카탈로그 동기화·Flyway `V5`·GIN 인덱스 5종) 및 `2026-11-24` Changelog 갱신, `TASKS.md`·`TASKS_PHASE_14.md` 완료 반영.
  - **검증 범위 및 증거**:
    - 전체 회귀 빌드(`check`, `jacocoTestReport`, `bootJar`, Checkstyle `main`/`test` 0건) `BUILD SUCCESSFUL`: 전체 **84개 클래스 / 366개 테스트 100% 통과**(failures=0, errors=0, skipped=0), JaCoCo `INSTRUCTION 91.49%` / `LINE 90.34%` / `BRANCH 70.91%` / `METHOD 93.10%` / `CLASS 98.97%`.
    - 로컬 PostgreSQL 18.7 + Redis 7 `prod` 프로파일(`ddl-auto: validate`, `phill-log-back-0.0.1-SNAPSHOT.jar`, 포트 `18086`) 2단계 라이브 스모크 100% 통과:
      - 신규 빈 DB(`phillog_p14_verify`, 검증 후 삭제): `flyway_schema_history` `1:SQL:true,2:SQL:true,3:SQL:true,4:SQL:true,5:SQL:true`, `pill_identification_items` GIN 인덱스 `5`종, `/actuator/health` `UP`.
      - 기존 `phillog` DB(`V5` 증분 `5:SQL:true`): `/actuator/health` `UP`, 실 식약처 `MdcinGrnIdntfcInfoService03` 백그라운드 병렬 동기화 `25,502`건 적재 완료, 실 API 검색 `원형+노랑+YH` `200`(`18`건 필터링)·`장방형+하양+TYLENOL` `200`(`1`건, `타이레놀정500밀리그램(아세트아미노펜)`)·조건 누락 `400 COMMON_INVALID_INPUT`, 임시 회원 탈퇴 `200`(PostgreSQL 잔여 임시 유저 `0`건, Redis 임시 캐시 정리).
    - `src/main/` 제품 소스 코드 무변경(`git diff --name-only src/main/` 0건) 및 수정/신규 파일 전체 UTF-8(No BOM)·CJK/치환문자 0건 확인.
  - **미실행 사항**: 없음.

- [x] `TASK-P14-PM-01` Phase 14 식약처 낱알식별 로컬 카탈로그 아키텍처 최종 검수, `SRS.md`/`API_SPEC.md`/`README.md`/`FEATURES.md` 반영 및 프론트엔드 문서 동기화
  - **Phase**: Phase 14
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-24
  - **목표**: `TASK-P14-DEV-01`~`DEV-02`, `TASK-P14-QA-01` 완료 산출물과 명세-구현 정합성을 최종 검수하고, `SRS.md`·`API_SPEC.md`의 낱알 식별 `Service03` 로컬 카탈로그 동기화 동작 반영 및 `README.md`·`FEATURES.md`·`front/.md/docs/*` 동기화를 완료한다.
  - **완료 기준 (DoD)**:
    - Flyway `V5__phase14_pill_identification_catalog.sql`(`pill_identification_items` + GIN 인덱스 5종) 및 `PillIdentification*` 구현 정합성을 검수하고 `.\gradlew.bat check --no-daemon` 전수 통과(`84개 클래스 / 366개 테스트`, Checkstyle 0건)를 재확인한다.
    - `SRS.md` v1.10.0(`5.16`절), `API_SPEC.md` v1.10.0(`14.1`절), `README.md`, `FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_14.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md`를 최종 완료 상태(`OPEN_BACKLOG=0`, `RECENT=5`)로 동기화한다.
    - 모든 수정 문서의 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성 및 `src/main/` 무변경을 확인한다.
  - **실제 결과**:
    - Flyway `V5` 스키마·GIN 인덱스 5종 확인 및 `.\gradlew.bat check --no-daemon` 재실행 완료(`84개 클래스 / 366개 테스트 통과`, failures=0, errors=0, skipped=0, Checkstyle 0건).
    - `back` 문서 6종 및 `front/.md/docs/*` 3종 v1.10.0 최종 릴리스 반영 완료(`OPEN_BACKLOG=0`, `RECENT=5`).
  - **검증 범위 및 증거**:
    - `.\gradlew.bat check --no-daemon` `BUILD SUCCESSFUL` (`CLASSES=84 TESTS=366 FAILURES=0 ERRORS=0 SKIPPED=0`).
    - 자동 검증 스크립트로 수정 문서 9종 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `OPEN_BACKLOG=0`/`RECENT=5`·`src/main/` 무변경 확인 완료.
  - **미실행 사항**: 없음.
