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
