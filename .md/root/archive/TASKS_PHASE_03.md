# TASKS_PHASE_03.md - Phase 03 Completed Task Archive

본 문서는 `AGENTS.md` 문서 관리 체계에 따라 Phase 03에서 완료된 작업의 상세 원문과 검증 이력을 보관한다.

---

## [x] `TASK-P03-DEV-01` 식약처 'e약은요' 공공데이터 OpenAPI 연동 및 `DrugCache`(JSONB) 캐싱 구현

- **우선순위**: P1
- **Phase**: 03
- **담당**: DEV
- **선행 조건**: `TASK-P02-DEV-03` (완료)
- **완료일**: 2026-11-10
- **목표**: Spring Framework 7 Declarative HTTP Client(`@HttpExchange`)를 사용하여 식품의약품안전처 'e약은요' API를 연동하고, 온디맨드 검색 결과를 `DrugCache`(PostgreSQL JSONB 포함)에 로컬 캐싱하며 프로필 맞춤형 주의 배지(`warnings`)를 생성한다.
- **완료 기준(DoD)**:
  - [x] 식약처 e약은요 HTTP Client 및 타임아웃/예외 격리 핸들링 구현
  - [x] 의약품 검색(`GET /api/v1/drugs/search?keyword=...`) 및 품목기준코드 상세 조회(`GET /api/v1/drugs/{itemSeq}`) API 구현
  - [x] 로컬 DB(`drug_caches`) 우선 조회 및 미존재/만료 시 외부 API 호출 후 Upsert 캐싱 로직, 소아/고령자/알레르기 키워드 주의 매칭 로직 구현 및 Mock 테스트 통과

### 진행 결과 및 판단 이력
1. **Spring Framework 7 Declarative HTTP Client(`@HttpExchange`) 기반 식약처 OpenAPI 연동 (`domain/drug/client`)**:
   - 식약처 OpenAPI 활용가이드(`IROS_239_의약품개요정보(e약은요) 서비스_v1.0.pdf`) 규격에 맞춰 `GET /getDrbEasyDrugList`를 선언한 `@HttpExchange` 인터페이스 `MfdsEasyDrugApi`와 응답 모델 `MfdsEasyDrugApiResponse`를 구현함.
   - `MfdsEasyDrugClient`에서 `SimpleClientHttpRequestFactory` 기반 연결/읽기 타임아웃(기본 3초/5초), 공공데이터포털 Encoding/Decoding 인증키 자동 정규화, 문항 내 `<p>`, `</p>`, `<br>` HTML 태그 정제, 그리고 외부 서버 오류 및 비정상 `resultCode`(`00` 정상, `03` 데이터 없음 외 코드) 수신 시 `BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR)`(`502`) 격리 처리를 구현함.
2. **로컬 DB(`drug_caches`) 우선 조회, JSONB 원본 보존 Upsert 캐싱 및 Stale 폴백 (`domain/drug/service/DrugService`)**:
   - `searchDrugs()` 및 `getDrugDetail()`에서 로컬 `drug_caches` 테이블을 우선 조회하고, 캐시 유효기간(`cacheTtlHours`, 기본 168시간) 내 데이터가 존재하면 외부 API 호출 없이 즉시 반환함.
   - 캐시 미존재 또는 만료 시 식약처 OpenAPI를 호출하여 정형 컬럼과 원본 JSON 맵(`DrugCache.rawPayload`, PostgreSQL 18 `JSONB`)을 `itemSeq` 기준으로 Upsert 저장함.
   - 외부 공공데이터 서버 장애 발생 시 로컬 DB에 만료된(Stale) 캐시 데이터가 존재하면 이를 폴백 반환하여 외부 장애로부터 핵심 기능을 격리함.
3. **프로필 맞춤형 주의 배지(`warnings`) 생성기 (`domain/drug/service/DrugSafetyWarningEvaluator`)**:
   - `Profile.birthDate` 기준 `CHILD`(만 12세 미만) 또는 `SENIOR`(만 65세 이상)이고 경고·주의사항 문항에 해당 연령 키워드(`소아`, `영아`, `유아`, `어린이`, `신생아` / `고령자`, `노인`)가 포함된 경우 `AGE_CAUTION` 배지를 생성함.
   - `Profile.allergyMemo`에서 추출한 키워드가 경고·주의사항·상호작용 문항에 포함될 경우 `ALLERGY_CONTRAINDICATION` 배지를 생성하여 반환함.

### 검증 기록
- **검증 시점**: 2026-11-10
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (`MockRestServiceServer`, Mockito, `@WebMvcTest`)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  .\gradlew.bat clean test check
  ```
- **실제 결과**: `BUILD SUCCESSFUL` (전체 21개 테스트 클래스, 93개 테스트 케이스 중 통과 93, 실패 0, 건너뜀 0)
  - `MfdsEasyDrugClientTest` (4건 통과): `@HttpExchange` 기반 JSON 파싱 및 `rawPayload` 변환, `resultCode=03` 빈 결과 처리, 5xx 및 비정상 `resultCode=22` 시 `DRUG_EXTERNAL_API_ERROR(502)` 변환, HTML 태그 정제 및 인증키 디코딩 정규화 검증
  - `DrugSafetyWarningEvaluatorTest` (3건 통과): 고령자(`SENIOR`), 소아(`CHILD`), 일반 성인(`ADULT`) 연령 주의 매칭 및 `allergyMemo` 키워드 매칭 검증
  - `DrugServiceTest` (6건 통과): 검색어 2자 미만 `400` 검증, 로컬 캐시 Hit 시 외부 API 미호출, 캐시 Miss 시 외부 API 호출 및 Upsert 저장, 외부 API 장애 시 Stale 캐시 폴백 및 미존재 시 `502`, 상세 조회 `profileId` 주의사항 포함 및 `404 DRUG_NOT_FOUND` 검증
  - `DrugControllerTest` (3건 통과): `GET /api/v1/drugs/search`, `GET /api/v1/drugs/{itemSeq}` 및 외부 장애 `502` 응답 규격 검증
- **증거 경로**:
  - 클라이언트 및 설정: `src/main/java/com/phillog/domain/drug/client/`, `src/main/resources/application.yaml`, `.env.example`
  - 도메인 코드: `src/main/java/com/phillog/domain/drug/{repository,dto,service,controller}/`
  - 테스트 코드: `src/test/java/com/phillog/domain/drug/client/MfdsEasyDrugClientTest.java`, `src/test/java/com/phillog/domain/drug/service/DrugSafetyWarningEvaluatorTest.java`, `src/test/java/com/phillog/domain/drug/service/DrugServiceTest.java`, `src/test/java/com/phillog/domain/drug/controller/DrugControllerTest.java`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: `@HttpExchange` 클라이언트 `MockRestServiceServer` 테스트, 맞춤형 주의 배지 평가기 단위 테스트, 캐시 Hit/Miss/Stale 폴백 단위 테스트, 컨트롤러 슬라이스 테스트 및 전체 빌드 검증 완료.
  - 미실행 사항: 실제 식약처 운영 OpenAPI 실네트워크 호출은 사용자의 `MFDS_API_SERVICE_KEY` 환경 변수 주입 후 로컬 구동 시 동작하며, 자동화 테스트에서는 `MockRestServiceServer`로 격리 검증함.

---

## [x] `TASK-P03-DEV-02` 프로필별 복용 약물(`Medication`) CRUD 및 잔여 수량 관리 API 구현

- **우선순위**: P1
- **Phase**: 03
- **담당**: DEV
- **선행 조건**: `TASK-P03-DEV-01` (완료)
- **완료일**: 2026-11-10
- **목표**: 특정 프로필에 복용 약물(공공데이터 연동 약품 또는 수기 입력 약물/영양제)을 등록하고 복용량·단위·잔여 수량·활성 상태·맞춤형 주의 배지를 관리하는 API를 구현한다.
- **완료 기준(DoD)**:
  - [x] 약물 등록(`POST /api/v1/profiles/{profileId}/medications`), 목록 조회(`GET /api/v1/profiles/{profileId}/medications`), 상세 조회(`GET /api/v1/profiles/{profileId}/medications/{medicationId}`), 수정(`PATCH /api/v1/profiles/{profileId}/medications/{medicationId}`), 복용 중단/비활성화(`DELETE /api/v1/profiles/{profileId}/medications/{medicationId}`) API 구현
  - [x] `DrugCache` 참조 약물과 수기 입력(`drugCacheId == null`) 약물 모두 정상 처리 확인 및 단위 테스트 통과

### 진행 결과 및 판단 이력
1. **식약처 공공데이터 연동 약물 및 수기 입력 약물/영양제 통합 등록 (`MedicationService.createMedication`)**:
   - `ProfileAccessValidator.validateEditorOrAbove(profileId, userId)`를 통해 `OWNER` 또는 `CAREGIVER_EDITOR` 권한을 검증함.
   - `request.itemSeq()`가 전달된 경우 `DrugService.getOrSyncDrugCacheByItemSeq()`로 로컬 `DrugCache` 조회 또는 식약처 API 동기화를 수행하여 연결하고, `null` 또는 공백인 경우 `drugCache = null`인 수기 입력 약물/영양제로 등록함.
   - `DrugSafetyWarningEvaluator.evaluate(drugCache, profile)`를 통해 추가 외부 API 호출 없이 프로필 맞춤형 주의 배지(`warnings`)를 응답에 포함함.
2. **잔여 수량 부족 경고(`lowStockWarning`) 계산 및 `LEFT JOIN FETCH` 조회 (`MedicationResponse`, `MedicationService`)**:
   - `API_SPEC.md` 7.1절 규격에 따라 `remainingQuantity != null && remainingQuantity <= dosageAmount * 3`일 때 `lowStockWarning = true`를 반환하도록 구현함.
   - 목록 조회(`GET /api/v1/profiles/{profileId}/medications?activeOnly=true`) 및 상세 조회 시 `LEFT JOIN FETCH m.drugCache` 쿼리를 사용하여 `DrugCache` 참조 약물과 수기 약물을 N+1 없이 단일 쿼리로 조회함.
3. **복용 기록(`IntakeLog`) 보존을 위한 Soft Delete 및 연결 스케줄 일괄 비활성화 (`MedicationService.deactivateMedication`)**:
   - 약물 삭제(`DELETE`) 또는 `PATCH`로 `active = false` 전환 시 `Medication.deactivate()`와 함께 `IntakeScheduleRepository.findByMedicationId(medicationId)`로 조회된 연결 스케줄들을 모두 `schedule.deactivate()` 처리하여 과거 복약 이력은 보존하면서 향후 스케줄/알림 대상에서 제외함.

### 검증 기록
- **검증 시점**: 2026-11-10
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (Mockito, `@WebMvcTest`)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  .\gradlew.bat clean test check
  ```
- **실제 결과**: `BUILD SUCCESSFUL` (전체 23개 테스트 클래스, 103개 테스트 케이스 중 통과 103, 실패 0, 건너뜀 0)
  - `MedicationServiceTest` (6건 통과): `itemSeq` 연동 약물 등록 및 주의 배지 생성, `itemSeq == null` 수기 약물 등록 및 `lowStockWarning` 판정, `activeOnly` 목록 조회, 미존재 약물 `404 MEDICATION_NOT_FOUND` 예외, 부분 수정 및 `lowStockWarning` 재계산, 비활성화(`DELETE`) 시 약물 및 연결 `IntakeSchedule` Soft Delete 검증
  - `MedicationControllerTest` (4건 통과): `POST`(`201`), 필수값 누락 `400 COMMON_INVALID_INPUT`, `GET` 목록(`200`), `PATCH` 및 `DELETE`(`200`) 엔드포인트 검증
- **증거 경로**:
  - 도메인 코드: `src/main/java/com/phillog/domain/medication/{dto,service,controller}/`
  - 테스트 코드: `src/test/java/com/phillog/domain/medication/service/MedicationServiceTest.java`, `src/test/java/com/phillog/domain/medication/controller/MedicationControllerTest.java`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: `MedicationService` 단위 테스트, `MedicationController` 슬라이스 테스트 및 전체 프로젝트 빌드·테스트 스위트 검증 완료.
  - 미실행 사항: 복약 체크(`TAKEN`) 및 취소에 따른 잔여 수량 차감·복원 연동은 `TASK-P03-DEV-04` 및 `TASK-P03-QA-01`에서 구현·통합 검증 예정.

---

## [x] `TASK-P03-DEV-03` 하이브리드 복약 스케줄(`IntakeSchedule`) 생성·수정·조회 API 구현

- **우선순위**: P1
- **Phase**: 03
- **담당**: DEV
- **선행 조건**: `TASK-P03-DEV-02` (완료)
- **완료일**: 2026-11-10
- **목표**: [SRS.md](../../docs/SRS.md) 5.1절의 하이브리드 스케줄 규칙(`TIME_SLOT` + 식전/식후 오프셋, `EXACT_TIME`, `INTERVAL_HOURS`)에 따라 복약 스케줄을 생성·관리하는 API를 구현한다.
- **완료 기준(DoD)**:
  - [x] `TIME_SLOT` 선택 시 `Profile` 슬롯 기준 시각 및 `MealTiming`(`BEFORE_MEAL` -30분, `AFTER_MEAL` +30분 등) 오프셋을 적용한 `plannedTime` 자동 산출 로직 구현
  - [x] 스케줄 등록(`POST /api/v1/profiles/{profileId}/schedules`), 프로필별 스케줄 목록 조회(`GET /api/v1/profiles/{profileId}/schedules`), 수정(`PATCH /api/v1/profiles/{profileId}/schedules/{scheduleId}`), 삭제/비활성화(`DELETE /api/v1/profiles/{profileId}/schedules/{scheduleId}`) API 구현
  - [x] 슬롯/절대시각/시간간격 유형별 시각 산출 및 요일 필터 검증 단위 테스트 통과

### 진행 결과 및 판단 이력
1. **하이브리드 스케줄 시각(`plannedTime`) 산출 및 요일 마스크 검증 컴포넌트 (`ScheduleTimeCalculator`)**:
   - `TIME_SLOT` 유형: `customPlannedTime` 미지정 시 `Profile`의 슬롯 기준 시각(`MORNING`, `LUNCH`, `DINNER`, `BEDTIME`)에 `MealTiming`(`BEFORE_MEAL` -30분, `AFTER_MEAL` +30분, 단 `BEDTIME` 슬롯 제외) 오프셋을 적용하여 `plannedTime`을 자동 산출함.
   - `EXACT_TIME`, `INTERVAL_HOURS` 유형: 필수값(`customPlannedTime`, `intervalHours` 1~24) 누락 또는 `endDate < startDate`, 잘못된 요일 코드 입력 시 `BusinessException(ErrorCode.SCHEDULE_INVALID_CONFIG)`(`400`)를 발생시키도록 구현함.
   - `isScheduledOnDate(schedule, targetDate)`: 스케줄·약물 활성 여부, 복용 시작·종료 기간, `daysOfWeekMask` 요일 포함 여부를 종합 판정하도록 구현함.
2. **스케줄 CRUD 및 당일 `IntakeLog`(`PENDING`) 즉시 보정·동기화·정리 (`IntakeScheduleService`, `IntakeScheduleController`)**:
   - 스케줄 등록(`POST`) 시 당일(`today`)이 복용 기간 및 요일에 해당하면 당일 `IntakeLog`(`PENDING`)를 즉시 보정 생성함.
   - 스케줄 수정(`PATCH`) 시 재산출된 `plannedTime`에 맞춰 당일 미체크(`PENDING`/`SNOOZED`) 로그의 `scheduledDateTime`을 함께 갱신하며, 비활성화되거나 당일이 복용 대상에서 제외되면 당일 미체크 로그를 정리함.
   - 스케줄 비활성화(`DELETE`) 시 `schedule.deactivate()`(`active = false`) 처리와 함께 당일 아직 복용 전인 `PENDING`/`SNOOZED` 로그만 삭제하고 이미 `TAKEN`인 로그는 보존함.

### 검증 기록
- **검증 시점**: 2026-11-10
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (Mockito, `@WebMvcTest`)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  .\gradlew.bat clean test check
  ```
- **실제 결과**: `BUILD SUCCESSFUL` (전체 26개 테스트 클래스, 115개 테스트 케이스 중 통과 115, 실패 0, 건너뜀 0)
  - `ScheduleTimeCalculatorTest` (5건 통과): `TIME_SLOT` + `MealTiming` 오프셋(`MORNING`+`AFTER_MEAL`, `LUNCH`+`BEFORE_MEAL`, `BEDTIME` 예외), `customPlannedTime` 우선 적용, `EXACT_TIME`/`INTERVAL_HOURS` 정규화, 잘못된 설정 시 `SCHEDULE_INVALID_CONFIG` 예외, `isScheduledOnDate` 기간·요일 판정 검증
  - `IntakeScheduleServiceTest` (4건 통과): 스케줄 등록 및 당일 `PENDING` 로그 즉시 생성, `medicationId` 필터 조회, `PATCH` 시 당일 `PENDING` 로그 시각 동시 갱신, `DELETE` 시 `PENDING` 로그 정리 및 `TAKEN` 로그 보존 검증
  - `IntakeScheduleControllerTest` (3건 통과): `POST`(`201`), `400 SCHEDULE_INVALID_CONFIG`, `GET`/`PATCH`/`DELETE`(`200`) 엔드포인트 검증
- **증거 경로**:
  - 도메인 코드: `src/main/java/com/phillog/domain/schedule/{dto,service,controller}/`, `src/main/java/com/phillog/domain/intake/entity/IntakeLog.java`
  - 테스트 코드: `src/test/java/com/phillog/domain/schedule/service/ScheduleTimeCalculatorTest.java`, `src/test/java/com/phillog/domain/schedule/service/IntakeScheduleServiceTest.java`, `src/test/java/com/phillog/domain/schedule/controller/IntakeScheduleControllerTest.java`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: 하이브리드 스케줄 시각 산출기 단위 테스트, 서비스 단위 테스트, 컨트롤러 슬라이스 테스트 및 전체 프로젝트 빌드·테스트 스위트 검증 완료.
  - 미실행 사항: 일자별 체크리스트 조회 시 On-Demand 보정 및 3단계 상태 전이(`TAKEN`/`SKIPPED`/`SNOOZED`)는 `TASK-P03-DEV-04`에서 구현 예정.

---

## [x] `TASK-P03-DEV-04` 일일 복약 기록(`IntakeLog`) 생성 및 3단계 상태 전이(`TAKEN`/`SKIPPED`/`SNOOZED`) API 구현

- **우선순위**: P1
- **Phase**: 03
- **담당**: DEV
- **선행 조건**: `TASK-P03-DEV-03` (완료)
- **완료일**: 2026-11-10
- **목표**: 일자별 복약 체크리스트(`IntakeLog`)를 하이브리드 선생성/On-Demand 보정 방식으로 조회하고, 복용 완료(`TAKEN`), 건너뜀(`SKIPPED`), 다시 알림(`SNOOZED`), 체크 취소(롤백) 상태 전이 및 잔여 수량 차감/복원 로직을 구현한다.
- **완료 기준(DoD)**:
  - [x] 특정 일자(`date`)의 프로필 복약 체크리스트 조회(`GET /api/v1/profiles/{profileId}/intake-logs?date=YYYY-MM-DD`) 시 On-Demand 보정 생성 및 `JOIN FETCH` 조회 구현
  - [x] 복용 상태 체크(`PATCH /api/v1/profiles/{profileId}/intake-logs/{logId}/status` - `TAKEN`, `SKIPPED`, `PENDING` 취소 롤백) 및 `checkedByUser` 기록, `Medication.remainingQuantity` 차감/복원 구현
  - [x] 다시 알림 요청(`POST /api/v1/profiles/{profileId}/intake-logs/{logId}/snooze` - 10분/30분, 최대 3회 제한) 구현 및 단위 테스트 통과

### 진행 결과 및 판단 이력
1. **일자별 복약 체크리스트 On-Demand 보정 생성 및 `JOIN FETCH` 단일 쿼리 조회 (`IntakeLogService.getDailyChecklist`)**:
   - 요청 일자(`targetDate`, 미입력 시 당일)가 당일 이후인 경우 해당 프로필의 활성 스케줄 중 `ScheduleTimeCalculator.isScheduledOnDate()`를 만족하고 아직 `(scheduleId, targetDate)` 로그가 없는 스케줄에 대해 `IntakeLog`(`status = PENDING`)를 즉시 보정 생성함.
   - `IntakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate`를 통해 `Medication`, `IntakeSchedule`, `checkedByUser`를 N+1 없이 단일 `JOIN FETCH`로 조회하고 상태별 카운트 요약(`DailyIntakeSummaryResponse`)과 함께 반환함.
2. **복약 상태 체크(`TAKEN`, `SKIPPED`, `PENDING` 취소 롤백) 및 잔여 수량 자동 차감·복원 (`IntakeLogService.updateIntakeStatus`)**:
   - `TAKEN` 전환 시: `Medication.deductQuantity()`로 1회 복용량만큼 잔여 수량을 차감(최소 0 유지)하고 `actualTakenAt` 및 체크 수행 회원(`checkedByUser`, 본인 또는 대리 보호자)을 기록함.
   - `TAKEN`에서 `PENDING`(취소 롤백) 또는 `SKIPPED`로 전환 시: `Medication.restoreQuantity()`로 차감되었던 1회 복용량을 복원함.
   - 동일 상태로의 중복 전이(`TAKEN -> TAKEN` 등) 또는 허용되지 않는 목표 상태(`SNOOZED`, `MISSED`) 직접 지정 시 `BusinessException(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION)`(`400`)를 발생시켜 수량 중복 차감·복원을 원천 방지함.
3. **다시 알림(Snooze: 10분/30분, 최대 3회 제한) (`IntakeLogService.snoozeIntakeLog`)**:
   - `PENDING` 또는 `SNOOZED` 상태인 복약 기록에 대해 `10분` 또는 `30분` 뒤 재알림(`nextSnoozeAt`)을 설정하고 `snoozeCount`를 1 증가시킴.
   - `snoozeCount >= 3`인 경우 `BusinessException(ErrorCode.INTAKE_SNOOZE_LIMIT_EXCEEDED)`(`400`) 예외를 반환함.

### 검증 기록
- **검증 시점**: 2026-11-10
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (Mockito, `@WebMvcTest`)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  .\gradlew.bat clean test check
  ```
- **실제 결과**: `BUILD SUCCESSFUL` (전체 28개 테스트 클래스, 123개 테스트 케이스 중 통과 123, 실패 0, 건너뜀 0)
  - `IntakeLogServiceTest` (5건 통과): 당일 체크리스트 On-Demand 보정 생성 및 요약 카운트 집계, `PENDING -> TAKEN` 체크 시 대리 보호자 기록 및 약물 잔여 수량 차감/`lowStockWarning` 판정, `TAKEN -> PENDING` 취소 롤백 시 잔여 수량 복원, 잘못된 상태 전이 시 `INTAKE_INVALID_STATUS_TRANSITION` 예외, Snooze 3회 성공 및 4회차 `INTAKE_SNOOZE_LIMIT_EXCEEDED` 예외 검증
  - `IntakeLogControllerTest` (3건 통과): `GET /api/v1/profiles/{profileId}/intake-logs`(`200`), `PATCH .../{logId}/status`(`200`), `POST .../{logId}/snooze`(`200` 및 `400 INTAKE_SNOOZE_LIMIT_EXCEEDED`) 검증
- **증거 경로**:
  - 도메인 코드: `src/main/java/com/phillog/domain/intake/{dto,service,controller}/`
  - 테스트 코드: `src/test/java/com/phillog/domain/intake/service/IntakeLogServiceTest.java`, `src/test/java/com/phillog/domain/intake/controller/IntakeLogControllerTest.java`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: `IntakeLogService` 단위 테스트, `IntakeLogController` 웹 슬라이스 테스트 및 전체 프로젝트 빌드·테스트 스위트 검증 완료.
  - 미실행 사항: Phase 03 전체 도메인 통합 검증은 `TASK-P03-QA-01`, 자정 배치 및 `MISSED` 자동 판정 스케줄러는 `TASK-P04-DEV-02`에서 수행 예정.

---

## [x] `TASK-P03-QA-01` 식약처 공공데이터 Mock 격리, 하이브리드 스케줄 및 복약 체크·수량 증감 통합 테스트 검증

- **우선순위**: P1
- **Phase**: 03
- **담당**: QA_DEVOPS
- **선행 조건**: `TASK-P03-DEV-04` (완료)
- **완료일**: 2026-11-10
- **목표**: 외부 공공데이터 API 장애/타임아웃 격리 동작과 하이브리드 스케줄 시각 산출, 복약 완료/취소 시 잔여 수량 차감·복원 정합성을 통합 검증한다.
- **완료 기준(DoD)**:
  - [x] 식약처 OpenAPI 정상 응답 캐싱 및 외부 API 오류 시 캐시 폴백/예외 응답 검증 완료
  - [x] `TIME_SLOT`(식전/식후), `EXACT_TIME`, `INTERVAL_HOURS` 스케줄 생성 및 일일 `IntakeLog` 상태 전이(`PENDING` -> `SNOOZED` -> `TAKEN` -> 롤백) 통합 테스트 전체 통과

### 진행 결과 및 판단 이력
1. **로컬 `.env` 환경변수 로드 보강 (`src/main/resources/application.yaml`)**:
   - 루트 `.env` 파일의 공공데이터 인증키(`MFDS_API_ServiceKey`) 등을 로컬 실행(`./gradlew bootRun`) 시 자동 로드할 수 있도록 `spring.config.import: optional:file:.env[.properties]`를 추가함(`test` 프로파일은 `src/test/resources/application.yaml` 및 `@MockitoBean`으로 완전 격리됨).
2. **식약처 공공데이터 OpenAPI Mock 격리 및 `DrugCache`(JSONB) 캐싱·Stale 폴백·장애 예외 통합 검증 (`DrugMedicationScheduleIntakeIntegrationTest.mfdsOpenApiCachingStaleFallbackAndFailureIsolation`)**:
   - 최초 검색(`GET /api/v1/drugs/search?keyword=타이레놀`) 시 외부 API 응답이 로컬 `drug_caches` 테이블의 JSONB(`raw_payload`) 컬럼까지 영속화되는지 검증함.
   - 유효기간(TTL 30일) 내 상세 조회(`GET /api/v1/drugs/200808876?profileId={childProfileId}`) 시 외부 식약처 API(`findByItemSeq`)를 재호출하지 않고(`verify(..., never())`) 로컬 캐시 Hit로 즉시 응답하며, 만 8세 소아 프로필의 연령 주의(`AGE_CAUTION: CHILD`) 및 알레르기 주의(`ALLERGY_MATCH: 아세트아미노펜`) 배지가 함께 반환됨을 검증함.
   - 캐시를 강제 만료(`lastSyncedAt = now - 31일`)시킨 뒤 식약처 OpenAPI에서 `502 DRUG_EXTERNAL_API_ERROR` 장애가 발생하더라도, 로컬 Stale 캐시로 안전하게 폴백하여 `200 OK`를 반환함을 검증함.
   - 로컬 캐시가 전혀 없는 품목(`999999999`) 조회 중 외부 API 장애 발생 시 `502 Bad Gateway`(`DRUG_EXTERNAL_API_ERROR`) 표준 에러 응답을 반환함을 검증함.
3. **하이브리드 복약 스케줄 4종 시각 산출 및 `IntakeLog` 3단계 상태 전이·약물 잔여 수량 차감/복원 통합 검증 (`DrugMedicationScheduleIntakeIntegrationTest.hybridSchedulesAndIntakeLogStateTransitionWithQuantitySync`)**:
   - 고령자 프로필(`morning=08:00`, `dinner=18:30`) 생성 및 편집 보호자(`CAREGIVER_EDITOR`) 공유 수락 후, 식약처 연동 약물(1회 2정, 잔여 8정)과 수기 입력 영양제(1회 1캡슐, 잔여 3캡슐)를 등록함.
   - `TIME_SLOT` 식전(`MORNING` + `BEFORE_MEAL` -> `07:30:00`), `TIME_SLOT` 식후(`DINNER` + `AFTER_MEAL` -> `19:00:00`), `EXACT_TIME`(`14:15:00`), `INTERVAL_HOURS`(`06:00:00`, `8시간` 간격) 스케줄 생성 및 당일 체크리스트(`GET /api/v1/profiles/{profileId}/intake-logs`) 시각 오름차순 정렬·요약 집계를 검증함.
   - 편집 보호자(`CAREGIVER_EDITOR`)의 다시 알림(`POST .../snooze`) 1~3회 성공(`PENDING -> SNOOZED`) 및 4회차 `400 INTAKE_SNOOZE_LIMIT_EXCEEDED` 차단을 검증함.
   - `SNOOZED -> TAKEN` 체크 시 대리 체크 수행자(`checkedByUserName = "박보호"`) 기록, 잔여 수량 `8.0 -> 6.0` 자동 차감 및 `lowStockWarning = true` 전환, 중복 `TAKEN` 요청 시 `400 INTAKE_INVALID_STATUS_TRANSITION` 차단, `TAKEN -> PENDING` 취소 롤백 시 `6.0 -> 8.0` 복원(`lowStockWarning = false`), 그리고 `TAKEN -> SKIPPED` 전환 시에도 잔여 수량이 `8.0`으로 정확히 복원됨을 통합 검증함.
4. **실제 약물·스케줄·복약기록 엔드포인트에 대한 `VIEWER` 쓰기 차단 및 스케줄 비활성화 시 이력 보존 검증 (`DrugMedicationScheduleIntakeIntegrationTest.viewerWriteBlockAndDeactivationLogPreservation`)**:
   - `VIEWER` 보호자는 약물·스케줄·복약 체크리스트 조회(`GET`)가 모두 허용(`200 OK`)되는 반면, 등록·수정·삭제·복약 체크·Snooze 요청 시 모두 `403 FORBIDDEN`(`PROFILE_ACCESS_DENIED`)으로 차단됨을 검증함.
   - 스케줄 비활성화(`DELETE`) 시 아직 미체크(`PENDING`)인 당일 로그는 정리되고, 이미 복용 완료(`TAKEN`)된 당일 로그는 이력 보존을 위해 삭제되지 않고 유지됨을 검증함.

### 검증 기록
- **검증 시점**: 2026-11-10
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (`@SpringBootTest`, `@AutoConfigureMockMvc`, H2 PostgreSQL Mode, `@MockitoBean`)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  $env:SPRING_PROFILES_ACTIVE = "test"
  .\gradlew.bat clean test check --no-daemon
  ```
- **실제 결과**: `BUILD SUCCESSFUL in 18s` (전체 29개 테스트 클래스, 126개 테스트 케이스 중 통과 126, 실패 0, 건너뜀 0, 오류 0)
  - `DrugMedicationScheduleIntakeIntegrationTest` (신규 통합 테스트 3건 전원 통과):
    1. `mfdsOpenApiCachingStaleFallbackAndFailureIsolation` — `PASSED`
    2. `hybridSchedulesAndIntakeLogStateTransitionWithQuantitySync` — `PASSED`
    3. `viewerWriteBlockAndDeactivationLogPreservation` — `PASSED`
  - Phase 01~03 기존 단위·슬라이스·통합 테스트 123건 회귀 검증 전원 통과
- **증거 경로**:
  - 통합 테스트 코드: `src/test/java/com/phillog/domain/intake/DrugMedicationScheduleIntakeIntegrationTest.java`
  - 환경 설정 파일: `src/main/resources/application.yaml`
  - 테스트 리포트: `build/reports/tests/test/index.html`, `build/test-results/test/TEST-com.phillog.domain.intake.DrugMedicationScheduleIntakeIntegrationTest.xml`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: 식약처 OpenAPI 연동 캐싱/Stale 폴백/502 예외 격리, 맞춤형 주의 배지(`CHILD`, `SENIOR`, `ALLERGY_MATCH`), 약물 CRUD 및 잔여 수량 부족 경고, 하이브리드 스케줄 4종 시각 산출 및 당일 로그 동기화, 복약 체크리스트 상태 전이(`PENDING`/`SNOOZED`/`TAKEN`/`SKIPPED`) 및 수량 자동 차감·복원, `OWNER`/`CAREGIVER_EDITOR`/`VIEWER` RBAC 통합 검증 완료.
  - 미실행 사항: Web Push 비동기 발송, 자정 선생성 및 미복용(`MISSED`) 자동 판정 스케줄러, 월간 캘린더·복약 순응도 통계 검증은 Phase 04(`TASK-P04-QA-01`)에서 수행 예정.
