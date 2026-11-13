# TASKS_PHASE_05.md - Phase 05 완료 보관 기록

본 문서는 `TASKS.md`의 Phase 05 완료 작업 원문과 검증 근거를 보관한다.

---

- [x] `TASK-P05-PM-01` 다중 식약처 OpenAPI(의약품 제품 허가정보·DUR 품목정보) 연동 기획, `SRS`/`API_SPEC` 개정 및 Phase 05 WBS 등록
  - 우선순위: P1
  - Phase: 05
  - 담당: PM
  - 선행 조건: `TASK-P04-PM-01`
  - 완료일: 2026-11-13
  - 목표: 기존 'e약은요' 단일 연동의 전문의약품(Rx) 미검색 한계와 단순 문자열 안전 경보 한계를 해소하기 위해, 공공데이터포털 OpenAPI 2종(**의약품 제품 허가정보 `DrugPrdtPrmsnInfoService08`**, **DUR 품목정보 `DURPrdlstInfoService03`**)의 Swagger 명세를 확인하고 도메인·API·작업 보드·프론트엔드 전달 문서를 개정한다.
  - 확인 및 확정 결과:
    - **공공데이터 Swagger 명세 확인**:
      - `DrugPrdtPrmsnInfoService08` (3종 오퍼레이션): `/getDrugPrdtPrmsnInq08`(`snake_case` 파라미터, `BIG_PRDT_IMG_URL`·`SPCLTY_PBLC`·`CANCEL_NAME` 보유), `/getDrugPrdtPrmsnDtlInq08`(`item_seq` 조회, `EE_DOC_DATA`·`UD_DOC_DATA`·`NB_DOC_DATA`·`PN_DOC_DATA` XML 문서 보유), `/getDrugPrdtMcpnDtlInq08`(`Pascal_snake_case` 파라미터 `Item_seq`·`Prduct`).
      - `DURPrdlstInfoService03` (9종 오퍼레이션): `/getDurPrdlstInfoList03` + 임상 8종(`getUsjntTabooInfoList03` 병용금기, `getSpcifyAgrdeTabooInfoList03` 특정연령대금기, `getPwnmTabooInfoList03` 임부금기, `getCpctyAtentInfoList03` 용량주의, `getMdctnPdAtentInfoList03` 투여기간주의, `getOdsnAtentInfoList03` 노인주의, `getEfcyDplctInfoList03` 효능군중복, `getSeobangjeongPartitnAtentInfoList03` 서방정분할주의; `camelCase` 파라미터 `itemSeq` 사용).
    - **도메인/API 개정 반영 (`SRS.md` v1.1.0, `API_SPEC.md` v1.1.0)**:
      - `Profile.pregnantOrNursing` 필드 추가 및 프로필 생성/수정/조회 계약 확장 (`B안` 확정).
      - `DrugCache` 하이브리드 필드(`etcOtcName`, `chart`, `mainIngredient`, `cancelName`, `dataSource`, `pnDocText`, `permitRawPayload`, `permitSyncedAt`) 및 신규 `DrugDurCache`(`drug_dur_caches`, 병용금기 JSONB + 효능군 + DUR 주의 텍스트) 모델 명세.
      - 허가 목록 중심 검색(`etcOtc`, `includeCanceled` 필터, Redis 6시간 검색 캐시) + `e약은요` 요약 보강 규칙 및 `DrugWarningResponse`(`severity`, `source`, `conflictingMedicationId` 등) 확장 명세.
      - 다건 처방전 등록 전 일괄 사전 점검 엔드포인트 `POST /api/v1/profiles/{profileId}/medications/dur-check` 신설 및 모든 DUR/안전 경고·점검 결과 내 **담당 의사·약사 상담 권고 문구** 필수 포함 정책 명문화.
    - **작업 분배 및 프론트 문서 동기화**:
      - `TASKS.md` Backlog에 `TASK-P05-DEV-01~03`, `TASK-P05-QA-01`, `TASK-P05-PM-02` 등록 완료.
      - `C:\dev\work\phil-log\front\.md\docs\` 내 `API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md` 동기화 완료.
  - 검증 범위 및 결과:
    - UTF-8 인코딩 및 CJK 깨짐 검증, 마크다운 상대 링크 무결성 검증, Swagger 오퍼레이션/파라미터/응답 필드명 대조 검수, `TASKS.md` `Recent Completions` 5개 제한 준수 및 `PM.md` 소스 코드 미수정 원칙(`git status` 확인) 검증 완료.
  - 미실행/유의 사항:
    - 본 작업은 PM 기획·명세 개정 작업이며, 실 API(`apis.data.go.kr`) 라이브 응답 샘플 호출 검증 및 백엔드 코드 구현·테스트는 후속 `TASK-P05-DEV-01~03` 및 `TASK-P05-QA-01`에서 수행한다.

---

- [x] `TASK-P05-DEV-01` `Profile.pregnantOrNursing` 확장 및 식약처 제품 허가정보·DUR OpenAPI 클라이언트/XML 파서 구현
  - 우선순위: P0
  - Phase: 05
  - 담당: DEV
  - 선행 조건: `TASK-P05-PM-01`
  - 완료일: 2026-11-13
  - GitHub Issue: `#1` (`feat/task-p05-dev-01-mfds-permit-dur-client` 브랜치 PR 연결)
  - 목표: `Profile` 엔티티·DTO에 `pregnantOrNursing`을 추가하고, 식약처 `DrugPrdtPrmsnInfoService08`(목록/상세/주성분) 및 `DURPrdlstInfoService03`(DUR 메타 및 안전성 8종) OpenAPI 클라이언트와 다형성 JSON/XML `<DOC>` 파서를 구현한다.
  - 구현 결과:
    - **프로필 확장 (`com.phillog.domain.profile`)**: `Profile.pregnantOrNursing`(`pregnant_or_nursing`, 기본 `false`), `ProfileCreateRequest`, `ProfileUpdateRequest`, `ProfileDetailResponse`, `ProfileSummaryResponse`, `ProfileService` 확장 완료.
    - **환경설정 (`application.yaml`, `.env.example`, `SecurityConfig`)**: `mfds.permit.*`, `mfds.dur.*` 프로퍼티(`MfdsPermitProperties`, `MfdsDurProperties`) 및 공용 서비스키 fallback 구성 완료.
    - **공용 파서 (`MfdsResponseSupport`, `MfdsXmlDocParser`)**: 인증키 정규화·타임아웃 빌더 공용화, `body.items` 다형성 JSON(`[]`, `{"item":[...]}`, `{"item":{...}}`, `""`) 안전 파싱, `header.resultCode`(`00`/`03`) 검증, XXE 차단 DOM 파서 및 `NB_DOC_DATA` 경고·상호작용·이상반응 섹션 분리 추출 구현.
    - **OpenAPI 클라이언트 (`MfdsPermitApi`, `MfdsPermitModels`, `MfdsPermitClient`, `MfdsDurApi`, `MfdsDurModels`, `MfdsDurClient`)**: 허가정보 3종(파라미터 케이스 `item_name`/`prdlst_Stdr_code`, `item_seq`, `Item_seq`/`Prduct` 정확 매핑) 및 DUR 9종(`camelCase` 파라미터 및 `fetchSafetyBundleByItemSeq` 일괄 조회) 구현.
  - 검증 범위 및 결과:
    - 신규 테스트 4개 클래스 10개 케이스(`MfdsResponseSupportTest`, `MfdsXmlDocParserTest`, `MfdsPermitClientTest`, `MfdsDurClientTest`) 및 `ProfileServiceTest`/`ProfileControllerTest` 보강 포함 전체 42개 테스트 클래스 161개 케이스 100% 통과(`failures=0, errors=0, skipped=0`), `.\gradlew.bat test check --no-daemon` 성공 확인.
  - 미실행/유의 사항:
    - 실 API 서비스키 환경에서의 라이브 응답 구조(`items` 래핑 여부, `CANCEL_NAME`, `SPCLTY_PBLC`) 실측 확인은 실제 키 배포/QA 단계에서 추가 확인 예정.

---

- [x] `TASK-P05-DEV-02` `DrugCache`/`DrugDurCache` 하이브리드 동기화·검색 캐싱 및 DUR 교차 검증 엔진 고도화
  - 우선순위: P0
  - Phase: 05
  - 담당: DEV
  - 선행 조건: `TASK-P05-DEV-01`
  - 완료일: 2026-11-13
  - GitHub Issue: `#3` (`feat/task-p05-dev-02-drug-dur-hybrid-sync` 브랜치 PR 연결)
  - 목표: `DrugCache`·`DrugDurCache` 하이브리드 데이터 모델을 구축하고, 허가 목록 중심 Redis 6시간 검색 캐싱, Java 25 Virtual Threads 기반 3종 OpenAPI 병렬 상세 동기화, 7종 DUR 규칙 + 알레르기 교차 검증 엔진 및 담당 의사·약사 상담 권고 문구 정책을 구현한다.
  - 구현 결과:
    - **엔티티·리포지토리 확장 (`com.phillog.domain.drug`)**: `DrugDataSource`(`EASY_DRUG`, `PERMIT_INFO`, `HYBRID`), `DurContraindicatedTarget`, `DrugDurCache`(`drug_dur_caches`, `contraindicatedItems`/`rawPayload` JSONB), `DrugDurCacheRepository`, `DrugCache` 허가 메타·`pnDocText`·`permitRawPayload`·`permitSyncedAt` 및 `DrugCacheRepository.findByItemSeqIn` 구현 완료.
    - **하이브리드 검색·동기화 (`DrugService`)**: `MfdsPermitClient.searchPermitList` 기반 검색(취소 품목 제외·`etcOtc` 필터·로컬 `e약은요` 요약 병합), fail-open Redis 6시간 캐시(`drug:search:{keyword}:{etcOtc}:{includeCanceled}:{page}:{size}`), 장애 시 DB stale fallback 구현 및 `Executors.newVirtualThreadPerTaskExecutor()` 기반 허가 상세·`e약은요`·DUR 번들 3종 병렬 상세 동기화 + `BIG_PRDT_IMG_URL` 보완·부분 장애 격리 완료.
    - **DTO & DUR 교차 검증 엔진 (`DrugSafetyWarningEvaluator`)**: `DrugSearchItemResponse`, `DrugDetailResponse`, `DrugDurSummaryResponse`, `DrugWarningResponse` 확장 및 8종 경고 타입(`AGE_CAUTION`, `PREGNANCY_CONTRAINDICATION`, `CONCOMITANT_CONTRAINDICATION`, `EFFICACY_DUPLICATION`, `SPLIT_CAUTION`, `DOSAGE_LIMIT`, `DURATION_LIMIT`, `ALLERGY_CONTRAINDICATION`)·양방향 병용/효능중복 교차 검증·`"담당 의사 또는 약사"` 상담 권고 문구 적용 완료.
  - 검증 범위 및 결과:
    - `DomainEntityMappingTest`(`DrugDurCache` JSONB 라운드트립), `DrugSafetyWarningEvaluatorTest`, `DrugServiceTest`, `DrugMedicationScheduleIntakeIntegrationTest` 확장 검증 및 `.\gradlew.bat test check --rerun-tasks --no-daemon` 실행 결과 전체 **42개 테스트 클래스 / 166개 테스트 케이스 100% 통과**(`failures=0, errors=0, skipped=0`) 확인.
  - 미실행/유의 사항:
    - `DrugController` 신규 필터 쿼리 파라미터(`etcOtc`, `includeCanceled`) 노출, `MedicationService` 등록 시 DUR 교차 경고 연동 및 `POST /api/v1/profiles/{profileId}/medications/dur-check` 신설은 후속 `TASK-P05-DEV-03`에서 구현한다.
    - 실 식약처 OpenAPI(`apis.data.go.kr`) 실측 응답 검증은 `TASK-P05-QA-01`에서 수행한다.

---

- [x] `TASK-P05-DEV-03` 검색 필터 확장, `POST .../medications/dur-check` 일괄 사전 체크 API 및 기존 API 연동 구현
  - 우선순위: P1
  - Phase: 05
  - 담당: DEV
  - 선행 조건: `TASK-P05-DEV-02`
  - 완료일: 2026-11-13
  - GitHub Issue: `#5` (`feat/task-p05-dev-03-dur-check-and-controllers` 브랜치 PR 연결)
  - 목표: `API_SPEC.md` v1.1.0 6.1~6.2절 및 7.1~7.3절 계약대로 `DrugController`, `MedicationController`, `MedicationService`를 확장하고 다건 DUR 사전 체크 API를 구현한다.
  - 구현 결과:
    - **`DrugController` 검색 필터 확장 (6.1절)**: `GET /api/v1/drugs/search`에 `etcOtc`(`ALL`/`ETC`/`OTC`, 기본 `ALL`), `includeCanceled`(기본 `false`) 쿼리 파라미터를 추가하고 `DrugService.searchDrugs(keyword, etcOtc, includeCanceled, page, size)` 및 잘못된 필터 `400 COMMON_INVALID_INPUT` 예외 매핑을 연결 완료.
    - **`MedicationDrugInfoResponse` & `MedicationService` 교차 경고 연동 (7.1~7.2절)**: `MedicationDrugInfoResponse`에 `etcOtcName`을 추가(기존 4-인자 호환 유지)하고, `createMedication`, `getMedications`, `getMedicationDetail`, `updateMedication`에서 프로필 내 다른 활성 복용 약물(`active=true`) 및 `DrugService.findDurCacheMapByItemSeqs(...)` 배치 조회를 연동해 N+1 없이 병용금기·효능군중복 교차 경고를 반환하도록 확장 완료.
    - **다건 DUR 사전 체크 API 신설 (`POST /api/v1/profiles/{profileId}/medications/dur-check`, 7.3절)**: `MedicationDurCheckRequest`(`@NotEmpty`, `@Size(min = 1, max = 20)`, `List<@NotBlank>`, `includeActiveMedications` 기본 `true`), `MedicationDurCheckResponse`, `DurConflictItemResponse`, `DurCheckItemResponse`를 구현하고 `VIEWER` 이상 권한 검증, 신규 후보 약물 상호 충돌 + 기존 활성 약물 충돌 + 단일 DUR·알레르기 평가 + `consultationNotice` + `404 DRUG_NOT_FOUND`/`400 COMMON_INVALID_INPUT` 예외 처리를 완료.
  - 검증 범위 및 결과:
    - `DrugControllerTest`(5건), `MedicationControllerTest`(6건), `MedicationServiceTest`(11건) 확장 및 `.\gradlew.bat test check --rerun-tasks --no-daemon` 실행 결과 전체 **42개 테스트 클래스 / 175개 테스트 케이스 100% 통과**(`failures=0, errors=0, skipped=0`) 확인.
  - 미실행/유의 사항:
    - Phase 05 전 구간 E2E 회귀 통합 테스트 및 실 OpenAPI 스모크 테스트는 후속 `TASK-P05-QA-01`에서 수행한다.

---

- [x] `TASK-P05-DEV-04` 기존 데이터 보유 PostgreSQL DB(`phillog`)에서 `Profile.pregnantOrNursing`·`DrugCache.dataSource` `NOT NULL` 컬럼 `ddl-auto: update` 누락 HTTP 500 결함 수정
  - 우선순위: P0
  - Phase: 05
  - 담당: DEV
  - 선행 조건: `TASK-P05-DEV-02`
  - 완료일: 2026-11-13
  - GitHub Issue: `#7` (`fix/task-p05-dev-04-05-ddl-and-mfds-guard` 브랜치 PR 연결)
  - 목표: 기존 레코드가 존재하는 PostgreSQL DB(`phillog`)에서 `ddl-auto: update` 기동 시 `ALTER TABLE ... NOT NULL` 실패로 API가 500 오류를 반환하지 않도록 DB 기본값·무중단 마이그레이션 호환성을 확보한다.
  - 구현 결과:
    - **`Profile.pregnantOrNursing` DB 기본값 보강**: [Profile.java](file:///c:/dev/work/phil-log/back/src/main/java/com/phillog/domain/profile/entity/Profile.java)의 `pregnant_or_nursing` 컬럼에 `@ColumnDefault("false")`를 추가함.
    - **`DrugCache.dataSource` DB 기본값 보강**: [DrugCache.java](file:///c:/dev/work/phil-log/back/src/main/java/com/phillog/domain/drug/entity/DrugCache.java)의 `data_source` 컬럼에 `@ColumnDefault("'EASY_DRUG'")`를 추가함.
  - 검증 범위 및 결과:
    - **수정 전 재현**: `phillog` 스냅샷 복제 DB(`phillog_repro`, `profiles` 40행·`drug_caches` 9행) 기동 시 `ERROR: column "data_source" of relation "drug_caches" contains null values` 및 `ERROR: column "pregnant_or_nursing" of relation "profiles" contains null values` 경고와 함께 `POST /api/v1/auth/signup` `HTTP 500` 재현 확인.
    - **수정 후 검증 (`phillog_repro` 및 실제 로컬 Docker `phillog`)**: `.\gradlew.bat bootRun` 기동 시 DDL 경고·오류 0건, PostgreSQL `information_schema.columns` 기준 `profiles.pregnant_or_nursing`(`NO`, `DEFAULT false`, 기존 40행 모두 `false`) 및 `drug_caches.data_source`(`NO`, `DEFAULT 'EASY_DRUG'::character varying`, 기존 9행 모두 `'EASY_DRUG'`) 정상 생성 확인. `POST /api/v1/auth/signup`(`userId=32`), `GET /api/v1/profiles`(`pregnantOrNursing=false`), `GET /api/v1/drugs/202005623`(`dataSource=EASY_DRUG`) 정상 응답 확인 후 임시 검증 계정 삭제 및 기존 40행/9행 무손실 보존 확인.
    - **단위·매핑 테스트**: `DomainEntityMappingTest`에 컬럼 생략 Native `INSERT` 기본값 검증 케이스 추가 및 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 **42개 테스트 클래스 / 179개 테스트 케이스 100% 통과**(`failures=0, errors=0, skipped=0`) 확인.
  - 미실행/유의 사항:
    - `TASK-P05-QA-01` 재개 검증(기존 `phillog` 대상 전체 QA E2E 회귀 및 `Phase05MultiApiDurSafetyIntegrationTest` 머지)은 `QA_DEVOPS` 담당 후속 진행.

---

- [x] `TASK-P05-DEV-05` 식약처 OpenAPI 비표준 게이트웨이 JSON 응답의 빈 결과(`404 DRUG_NOT_FOUND`) 오분류 방지 방어 강화
  - 우선순위: P2
  - Phase: 05
  - 담당: DEV
  - 선행 조건: `TASK-P05-DEV-02`
  - 완료일: 2026-11-13
  - GitHub Issue: `#8` (`fix/task-p05-dev-04-05-ddl-and-mfds-guard` 브랜치 PR 연결)
  - 목표: 식약처 OpenAPI 일시 혼잡·게이트웨이 래퍼 오류 응답(`header`·`body` 동시 누락 JSON, `header.resultCode` 누락 + `body` 부재 JSON 등) 수신 시 `404 DRUG_NOT_FOUND`로 오분류하지 않고 `502 DRUG_EXTERNAL_API_ERROR`로 정확히 격리한다.
  - 구현 결과:
    - **공용 응답 구조 검증 강화 ([MfdsResponseSupport.java](file:///c:/dev/work/phil-log/back/src/main/java/com/phillog/domain/drug/client/MfdsResponseSupport.java))**: `isNoDataOrValidateEnvelope(...)` 헬퍼를 추출하여 정상 무데이터 응답(`resultCode = "03"`)만 빈 결과로 허용하고, `header`·`body` 동시 누락, `header` 내 `resultCode` 누락/비정상 타입, `resultCode = "00"`이나 `body` 객체 누락/빈 문자열 응답을 `BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR)`로 격리함.
    - **`e약은요` 클라이언트 일원화 ([MfdsEasyDrugClient.java](file:///c:/dev/work/phil-log/back/src/main/java/com/phillog/domain/drug/client/MfdsEasyDrugClient.java))**: 중복 `RESULT_CODE_*` 상수를 제거하고 `validateApiResponse`가 공용 `MfdsResponseSupport.isNoDataOrValidateEnvelope`를 호출하도록 통합함.
    - **불필요한 `drug_dur_caches` 시퀀스 롤백 방지 ([DrugService.java](file:///c:/dev/work/phil-log/back/src/main/java/com/phillog/domain/drug/service/DrugService.java))**: 신규 품목 단건 동기화 시 `permit`과 `e약은요`가 모두 비어 있거나 외부 오류로 실패한 경우 `upsertDurCache` 호출 전에 먼저 `DRUG_EXTERNAL_API_ERROR`/`DRUG_NOT_FOUND`를 판정하도록 순서를 정비함.
  - 검증 범위 및 결과:
    - `MfdsResponseSupportTest`, `MfdsEasyDrugClientTest`, `DrugServiceTest` 비표준 게이트웨이 JSON(`{}`, `OpenAPI_ServiceResponse`, `resultCode` 누락 `header`, `body` 누락 `"00"` 응답 등) 및 DUR 시퀀스 선점 차단 테스트 추가 후 `.\gradlew.bat test check --rerun-tasks --no-daemon` 전체 **42개 테스트 클래스 / 179개 테스트 케이스 100% 통과**(`failures=0, errors=0, skipped=0`) 확인.
  - 미실행/유의 사항:
    - 실제 공공데이터 게이트웨이 간헐적 비표준 응답은 장애 재발 시점에 운영/스모크 로그를 통해 간접 확인.

---

- [x] `TASK-P05-QA-01` 다중 식약처 OpenAPI 통합 검색·DUR 교차검증·임부금기·사전체크 E2E 회귀 검증 (완료일: 2026-11-13)
  - 우선순위: P0 | Phase: 05 | 담당: QA_DEVOPS | 선행 조건: `TASK-P05-DEV-03` (`TASK-P05-DEV-04`, `TASK-P05-DEV-05` 수정 병합 포함)
  - 주요 검증 및 산출물:
    - `Phase05MultiApiDurSafetyIntegrationTest`(3개 E2E 시나리오) 추가:
      1. 허가정보(`getDrugPrdtPrmsnInq08`)·기존 `HYBRID`(`EASY_DRUG`) 병합 검색, `etcOtc`/`includeCanceled` 필터링, Redis 6시간 캐시(`drug:search:...`) HIT/장애 fail-open 폴백 및 잘못된 `etcOtc` 입력 `400` 검증
      2. `pregnantOrNursing=true` 프로필 임부금기 `PREGNANCY_CONTRAINDICATION(DANGER)`·`durSummary`·상담 안내 문구 노출, `PATCH` 전환 시 경고 해제, DUR 장애 시 `HYBRID` `200 OK` 부분 폴백 검증
      3. 활성(`199201802`+`200410090` 병용금기 `DANGER`) 및 후보 간(`200410090`+`200210097` 효능군중복 `WARNING`) `POST /api/v1/profiles/{profileId}/medications/dur-check` 교차검증, Soft Delete 비활성 약물(`active=false`) 제외, `VIEWER`/`OWNER`/외부인 RBAC, 21건 초과 `400`, 미존재 `999999999` `404 DRUG_NOT_FOUND` + `drug_dur_caches` 무오염, 비표준 게이트웨이 JSON `999999998` `502 DRUG_EXTERNAL_API_ERROR` + `drug_dur_caches` 무오염 검증
    - 블로커 발견·재검증 이력: 1차 검증에서 기존 데이터 잔존 `phillog` DB 기동 시 `ddl-auto: update` 컬럼 생성 실패(`TASK-P05-DEV-04`) 및 비표준 JSON `404` 오분류(`TASK-P05-DEV-05`)를 발견해 `[DEV]` 백로그로 등록한 뒤, DEV 수정 브랜치(`fix/task-p05-dev-04-05-ddl-and-mfds-guard`) 병합 및 회귀 테스트 보강 후 재검증 통과함.
  - 검증 범위 및 결과:
    - `.\gradlew.bat clean test check --no-daemon` (JDK 25): `BUILD SUCCESSFUL in 24s`, JUnit XML 기준 전체 **43개 테스트 클래스 / 182개 테스트 케이스 100% 통과** (`failures=0, errors=0, skipped=0`; `Phase05MultiApiDurSafetyIntegrationTest` 3건, `DomainEntityMappingTest` 6건, `MfdsEasyDrugClientTest` 5건, `MfdsResponseSupportTest` 3건, `DrugServiceTest` 9건 포함).
    - 실 로컬 Docker(`phillog` PostgreSQL + Redis) 및 `.env` 실 API Key 라이브 검증:
      - 1차 격리 DB(`phillog_qa_smoke`)에서 `DrugPrdtPrmsnInfoService08`/`DrbEasyDrugInfoService`/`DURPrdlstInfoService03` `items` 실응답 구조 및 `HYBRID`/`PERMIT_INFO` 동기화 실측 완료.
      - DEV-04/05 병합 후 기존 데이터가 존재하는 기본 로컬 `phillog` DB에 `bootRun`(`--server.port=18080` 임시 포트 사용, 기존 8080 IDE 실행 프로세스와 분리) 기동 시 **DDL 경고·오류 0건** 및 `GET /api/health`(`200`), 회원가입 기본 프로필 `pregnantOrNursing=false`, 임부 프로필(`true`) 생성, `리피토정10` `ETC` 검색(`606ms` -> Redis HIT `9ms`, `ttl=21568s`), `200410090` 상세(`PERMIT_INFO`, `hasPregnancyTaboo=true`, `PREGNANCY_CONTRAINDICATION:DANGER`), `202106092` 상세(`EASY_DRUG`), 미존재 `999999999`(`404 DRUG_NOT_FOUND`, `drug_dur_caches` 0건), 활성 약물(`199201802`, `200210097`) 기준 `dur-check`(`CONCOMITANT_CONTRAINDICATION:DANGER`, `EFFICACY_DUPLICATION:WARNING`, 상담 안내 문구) E2E 통과 확인.
      - 검증 후 임시 QA 계정·프로필·복용약물 정리 및 `phillog` 스키마·데이터 보존(`profiles` 41/41 `pregnant_or_nursing` NOT NULL, `drug_caches` 15/15 `data_source` NOT NULL) 확인 완료.
  - 미실행/유의 사항:
    - 실시간 공공데이터 게이트웨이 간헐적 비표준 JSON 장애는 테스트 환경에서 WireMock/MockWebServer로 회귀 검증함(`.env` 인증키 원문은 보안 원칙상 문서에 미기록).

---

- [x] `TASK-P05-PM-02` Phase 05 다중 식약처 API · DUR 고도화 완료 검수 및 `FEATURES.md` 릴리스 반영
  - 우선순위: P1
  - Phase: 05
  - 담당: PM
  - 선행 조건: `TASK-P05-QA-01`
  - 완료일: 2026-11-13
  - 목표: `TASK-P05-DEV-01~03` 및 `TASK-P05-QA-01` 완료 후 실응답 JSON 구조 보완 여부, 37개 API 명세 정합성, `FEATURES.md` 기능 목록/파일 경로 최신화 및 `front/.md/docs/*` 최종 구현 상태 배지 정리를 수행한다.
  - 확인 및 반영 결과:
    - **실응답 JSON 구조 및 코드·QA 정합성 검수**: `TASK-P05-QA-01`(커밋 `0eb440c`, `.env` 실 API 키 + 기본 로컬 `phillog` DB 스모크 및 `43개 테스트 클래스 / 182개 케이스` E2E 통과) 기준 `DrugPrdtPrmsnInfoService08`/`DrbEasyDrugInfoService`/`DURPrdlstInfoService03` `items` 실응답 파싱 정상 및 추가 파서 수정 불필요(`TASK-P05-DEV-04` DB `@ColumnDefault`·`TASK-P05-DEV-05` 비표준 JSON `502` 격리로 보완 완료) 확인함.
    - **37개 API 명세 및 구현 세부 계약 동기화 (`back/.md/docs/API_SPEC.md`, `front/.md/docs/API_SPEC.md`, `SRS.md`)**:
      - `API_SPEC.md` 양쪽 문서의 Phase 05 `"반영 예정"` 상태 배너를 **"구현 및 E2E QA 검증 완료(37개 엔드포인트 서버 반영)"**로 전환함.
      - 실제 구현(`DrugController`, `DrugService`, `DrugDetailResponse`, `DrugDurSummaryResponse`, `DrugSafetyWarningEvaluator`, `MedicationService`, `SecurityConfig`) 대조 결과를 반영해 검색 `drugCacheId: null`(미캐싱 품목), `etcOtc` `400` 검증·`size`(`1~50`, 범위 외 `10` 폴백)·`HYBRID` 승격·DB 부분 폴백·필터링 `totalElements` 보정, 상세 `durSummary` `@JsonInclude(NON_NULL)` 생략·병렬 폴백/`502` 조건, `dur-check` `itemSeqs` 중복 제거·`hasWarning`(`INFO` 포함) 기반 `consultationNotice` 2종 분기·`conflicts` vs `items[].warnings` 구조를 명시함.
    - **`FEATURES.md` 및 `README.md` 릴리스 반영**: `FEATURES.md` 카탈로그(Profile 임신·수유부 토글, Public Drug Search 허가정보+e약은요+DUR 통합 경보, Medication 교차 경고 및 `dur-check`) 및 2026-11-13 Changelog(`TASK-P05-PM-01~02`, `DEV-01~05`, `QA-01`)를 현행화하고 `README.md` Phase 05 로드맵을 `(완료)`로 전환함.
    - **프론트엔드 전달 문서(`C:\dev\work\phil-log\front\.md\docs\*`) 최종 동기화**: `API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`의 `*(Phase 05 예정)*` 표기를 모두 완료 상태로 정리하고 TypeScript/UI 연동 유의사항(`drugCacheId` nullable, `durSummary` optional, `dur-check` `conflicts`/`items` 분리 렌더링)을 반영함.
    - **보관 정합성 검수**: `TASKS_PHASE_05.md`에 Phase 05 전 작업(`PM-01`, `DEV-01~05`, `QA-01`, `PM-02`) 8건 원문 누락 없이 보관 및 `TASKS.md` `Recent Completions` 5건 제한 준수 확인함.
  - 검증 범위 및 결과:
    - PowerShell 정규식 검사 기준 수정 문서 9종(`back`: `API_SPEC.md`, `SRS.md`, `FEATURES.md`, `TASKS.md`, `TASKS_PHASE_05.md`, `README.md` / `front`: `API_SPEC.md`, `FRONTEND_HANDOFF.md`, `PROJECT_OVERVIEW.md`) 모두 `CJK 한자·일본어·치환문자(U+FFFD) 0건` 및 UTF-8 정상 인코딩 확인.
    - `Compare-Object` 기준 `back/.md/docs/API_SPEC.md`와 `front/.md/docs/API_SPEC.md` 간 참조 링크(`[SRS.md]` vs `[FRONTEND_HANDOFF.md]`) 외 본문 100% 일치 및 Section 2 엔드포인트 요약표 `37개` 행 확인.
    - `FEATURES.md` 내 기재 Java 파일 52종 및 `archive/TASKS_PHASE_01~05.md` 실존 여부 전수 검증(`MISSING 0건`), `git status` 기준 `PM.md` 소스 코드 미수정 원칙 준수 확인.
  - 미실행/유의 사항:
    - 프론트엔드 실제 UI 구현(`C:\dev\work\phil-log\front\src\*`)은 Phase 04 상태(`11a4b22`)이며, 본 작업에서 최신화한 `front/.md/docs/*`를 기준으로 별도 프론트엔드 세션에서 Phase 05 UI 연동 개발을 진행한다.
