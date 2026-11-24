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
