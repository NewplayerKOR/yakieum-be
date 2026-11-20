# TASKS_PHASE_13.md - Phase 13 완료 작업 원문 보관

- **대상 Phase**: Phase 13 (프론트엔드 권장 사항 6~7절 수용: OCR 약물명 특수문자 정규화·단계적 폴백 매칭 & 외용제 투여경로 `AdministrationRoute`·도포 단위 확장 및 Web Push 문구 맥락화)
- **상위 관리 문서**: [TASKS.md](../TASKS.md)

---

- [x] `TASK-P13-PM-01` Phase 13(OCR 약물명 정규화·폴백 매칭 & 외용제 투여경로·단위 확장) `SRS.md`/`API_SPEC.md` v1.9.0 개정, WBS 할당 및 프론트엔드 문서 동기화
  - **Phase**: Phase 13
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-20
  - **목표**:
    1. 프론트엔드 개선 권장 사항(`front/.md/docs/BACKEND_RECOMMENDATIONS.md` 6~7절)을 수용하여 OCR 약물명 특수문자 정규화·단계적 폴백 매칭 및 외용제 투여경로(`AdministrationRoute` 6종)·도포 단위(`DosageUnit` `APPLY`/`GRAM` 추가 총 10종)·Web Push 문구 맥락화 사양을 `SRS.md` v1.9.0(`5.15`절) 및 `API_SPEC.md` v1.9.0에 확정 반영한다.
    2. `TASKS.md` Backlog에 Phase 13 실행 WBS 4건(`TASK-P13-DEV-01`, `TASK-P13-DEV-02`, `TASK-P13-QA-01`, `TASK-P13-PM-02`)을 등록하고 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 3종을 v1.9.0 사전 계약 상태로 동기화한다.
  - **완료 기준 (DoD)**:
    - `SRS.md` v1.9.0(`5.15`절) 및 `API_SPEC.md` v1.9.0(64개 API·33개 `ErrorCode` 유지, 하위 호환 확장)에 OCR 3단계 폴백 매칭, Flyway `V4`, `AdministrationRoute` 6종, `DosageUnit` 10종, 응답 DTO 전파 및 Web Push `"사용"` 분기 규칙이 명시된다.
    - `TASKS.md` Backlog에 Phase 13 DEV/QA/PM 작업 4건이 등록되고 `Recent Completions` 최대 5건 규칙 및 `TASKS_PHASE_13.md` 보관 링크가 유지된다.
    - `front/.md/docs/*` 3종이 v1.9.0과 동기화되고 모든 수정 문서가 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성·제품 소스 코드 무변경 기준을 통과한다.
  - **실제 결과**:
    - `SRS.md` v1.9.0, `API_SPEC.md` v1.9.0, `README.md`, `TASKS.md`, `archive/TASKS_PHASE_13.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 개정·동기화 완료.
  - **검증 범위 및 증거**:
    - 자동 검증 스크립트로 수정 문서 전체 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `RECENT=5`/`OPEN_BACKLOG=4`·`src/main/` 무변경 확인 완료.
  - **미실행 사항**: 없음 (구현·검증은 `TASK-P13-DEV-01`~`DEV-02` 및 `TASK-P13-QA-01`에서 수행).

- [x] `TASK-P13-DEV-01` 처방전 OCR 추출 약물명 특수문자(`_`, `-`, `/` 등) 정규화 및 3단계 폴백 식약처 매칭 개선 (`BACKEND_RECOMMENDATIONS.md` 6절)
  - **Phase**: Phase 13
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-20
  - **목표**: `SRS.md` v1.9.0(`5.15` 1절) 및 `API_SPEC.md` v1.9.0(`14.4`절) 계약에 따라 `MedicationOcrService.matchDrugByName()`에 특수 구분자(`_`, `/`, `\`, `-`, `·`, `,`) 공백 치환 정규화 및 3단계 순차 폴백(정규화 전체 → 괄호·함량/단위 제거 핵심 품목명 → 첫 의미 토큰, `LinkedHashSet` 중복 방지) 검색을 구현한다(원본 `rawMedicationName` 유지).
  - **완료 기준 (DoD)**:
    - `"타이레놀정_500mg"`, `"코싹엘정-10mg(함량)"` 등 특수문자·함량 포함 OCR 항목의 식약처 자동 매칭 및 `durCheck` 연동 검증 단위/통합 테스트 추가.
    - `.\gradlew.bat clean check jacocoTestReport --no-daemon` 100% 통과(Checkstyle 0건).
  - **실제 결과**:
    - `MedicationOcrService`에 `buildSearchCandidates()`(`LinkedHashSet` 기반 3단계 폴백 후보 생성) 및 순차 매칭 로직을 구현하고 원본 `rawMedicationName`을 응답에 보존함.
  - **검증 범위 및 증거**:
    - `MedicationOcrServiceTest`, `Phase13OcrRouteIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 79개 클래스 / 349개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `89.96%`, UTF-8 무결성 확인).
  - **미실행 사항**: 없음 (독립 QA·실서버 스모크는 `TASK-P13-QA-01`에서 수행).

- [x] `TASK-P13-DEV-02` 외용제 투여경로(`AdministrationRoute`)·도포 단위(`DosageUnit` `APPLY`/`GRAM`) 확장, Flyway `V4` 및 Web Push 문구 맥락화 (`BACKEND_RECOMMENDATIONS.md` 7절)
  - **Phase**: Phase 13
  - **담당**: DEV
  - **우선순위**: P1
  - **완료일**: 2026-11-20
  - **목표**: `SRS.md` v1.9.0(`5.15` 2~3절) 및 `API_SPEC.md` v1.9.0 계약에 따라 `AdministrationRoute` 6종, `DosageUnit` 10종(`APPLY`, `GRAM` 추가), Flyway `V4`, 요청/응답 DTO 7종 하위 호환 전파 및 비경구 약물 Web Push `"사용"` 문구 맥락화를 구현한다.
  - **완료 기준 (DoD)**:
    - `administrationRoute` 미전달 시 생성 기본값 `ORAL`·수정 시 기존 값 유지 등 기존 Phase 01~12 하위 호환성 100% 유지.
    - 비경구 단건/전원 비경구 그룹 알림 `"사용"` 분기 및 경구·혼재 그룹 `"복용"` 유지 단위/통합 테스트 추가.
    - `.\gradlew.bat clean check jacocoTestReport --no-daemon` 100% 통과(Checkstyle 0건).
  - **실제 결과**:
    - `AdministrationRoute` 6종, `DosageUnit` `APPLY`/`GRAM`(총 10종), Flyway `V4__phase13_medication_administration_route.sql`(`administration_route` 컬럼·체크 제약 추가 및 `medications_dosage_unit_check` 10종 갱신), `Medication` 엔티티(`@ColumnDefault("'ORAL'")`), `MedicationService`, `MedicalReportService`, 요청/응답 DTO 7종 하위 호환 오버로딩 및 `IntakeNotificationBatchService`·`IntakeLogService`·`PrnIntakeLogService` Web Push `"사용"` 문구 분기를 구현함.
  - **검증 범위 및 증거**:
    - `Phase13OcrRouteIntegrationTest` 및 `.\gradlew.bat clean check jacocoTestReport --no-daemon` 전체 79개 클래스 / 349개 테스트 100% 통과(Checkstyle 0건, JaCoCo Line `89.96%`, UTF-8 무결성 확인).
  - **미실행 사항**: 없음 (Flyway `V4` PostgreSQL 18 `prod` 실서버 스모크는 `TASK-P13-QA-01`에서 수행).

- [x] `TASK-P13-QA-01` Phase 13 OCR 약물명 정규화 매칭·외용제 투여경로·Flyway `V4` 통합 E2E QA 검증
  - **Phase**: Phase 13
  - **담당**: QA / DevOps
  - **우선순위**: P1
  - **완료일**: 2026-11-20
  - **목표**: `TASK-P13-DEV-01`~`DEV-02` 구현물을 `SRS.md`/`API_SPEC.md` v1.9.0 계약과 대조하고 독립 E2E 통합 테스트(`Phase13QaEndToEndVerificationTest`), Flyway `V1`~`V4` `prod`(`ddl-auto: validate`) 실서버 스모크 검증 완료 후 `FEATURES.md`를 갱신한다.
  - **완료 기준 (DoD)**:
    - `Phase13QaEndToEndVerificationTest` 신설: OCR 특수문자 정규화·3단계 폴백·`durCheck` 연동, 외용제(`TOPICAL`/`APPLY`/`GRAM`) CRUD 및 5종 응답 DTO 전파·하위 호환 `ORAL` 기본값, 비경구/혼재 Web Push 문구 분기 검증.
    - `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon` 100% 통과(Checkstyle 0건), 로컬 PostgreSQL 18 + Redis 7 `prod` Flyway `V4` 기동·실 API 스모크 통과 및 `FEATURES.md` 갱신.
  - **실제 결과**:
    - `src/test/java/com/phillog/domain/phase13/Phase13QaEndToEndVerificationTest.java` 신설(3개 교차 E2E 시나리오: `QA-E2E-1` OCR 특수문자 정규화 2차/3차 폴백 매칭·특수문자 전용 스킵·원본 보존·기존 활성 약물 병용금기 DUR `DANGER` 자동 충돌 연동, `QA-E2E-2` `AdministrationRoute` 6종·`DosageUnit` `APPLY`/`GRAM` CRUD·하위 호환 `ORAL` 기본값·미지원 Enum `400`·5종 응답 DTO 전파, `QA-E2E-3` 비경구 단건 정시/Snooze/`MISSED` 보호자 알림 `"사용"` 및 대리 완료 `batch-status` 전원 비경구 `"사용"` vs 경구+비경구 혼재 `"복약"` 분기).
    - `.md/root/FEATURES.md` 기능 카탈로그(OCR 3단계 폴백·멀티 프로바이더, 약물 `AdministrationRoute`/`APPLY`/`GRAM` 확장, Scheduler 비경구 문구 맥락화) 및 Changelog 갱신, `TASKS.md`·`TASKS_PHASE_13.md` 완료 반영.
  - **검증 범위 및 증거**:
    - `.\gradlew.bat clean check jacocoTestReport bootJar --no-daemon` `BUILD SUCCESSFUL`: 전체 `80개 클래스 / 352개 테스트` 100% 통과(failures=0, errors=0, skipped=0), Checkstyle `0건`, JaCoCo `INSTRUCTION 91.06%` / `LINE 90.07%` / `BRANCH 70.64%` / `METHOD 92.67%` / `CLASS 98.60%`.
    - 로컬 PostgreSQL 18.7 + Redis 7 `prod` 프로파일(`ddl-auto: validate`, `phill-log-back-0.0.1-SNAPSHOT.jar`, 포트 `18085`) 2단계 라이브 스모크 100% 통과:
      - 신규 빈 DB(`phillog_p13_verify`, 검증 후 삭제): `flyway_schema_history` `1:SQL:true,2:SQL:true,3:SQL:true,4:SQL:true`, `/actuator/health` `UP`.
      - 기존 `phillog` DB(`V4` 증분 `4:SQL:true`): `/actuator/health` `UP`, 기본값 `ORAL`·`TOPICAL`/`APPLY`→`GRAM` 유지·미지원 Enum `400`·Schedule/IntakeLog/PRN/MedicalSummary 5종 DTO 전파·OCR Draft `MOCK` `200`·임시 회원 탈퇴 `200`(PostgreSQL 잔여 임시 유저 `0`건).
    - `src/main/` 제품 소스 코드 무변경(`git diff --name-only src/main/` 0건) 및 수정 파일 전체 UTF-8(No BOM)·CJK/치환문자 0건 확인.
  - **미실행 사항**: 없음.

- [x] `TASK-P13-PM-02` Phase 13 최종 검수, `BACKEND_RECOMMENDATIONS.md` 6~7절 완료 전환 및 릴리스·프론트엔드 문서 최종 동기화
  - **Phase**: Phase 13
  - **담당**: PM
  - **우선순위**: P1
  - **완료일**: 2026-11-20
  - **목표**: `TASK-P13-DEV-01`~`DEV-02`, `TASK-P13-QA-01` 완료 산출물과 명세-구현 정합성을 최종 검수하고, `API_SPEC.md`·`README.md`·`FEATURES.md` 릴리스 반영 및 `front/.md/docs/*`(`BACKEND_RECOMMENDATIONS.md` 6~7절 `완료(Resolved)` 전환 포함) 최종 동기화를 완료한다.
  - **완료 기준 (DoD)**:
    - `AdministrationRoute` 6종, `DosageUnit` 10종, Flyway `V4__phase13_medication_administration_route.sql` 및 OCR 3단계 폴백 매칭 구현이 `SRS.md`/`API_SPEC.md` v1.9.0과 일치함을 검수하고 `.\gradlew.bat check --no-daemon` 전수 통과(`80개 클래스 / 352개 테스트`, Checkstyle 0건)를 재확인한다.
    - `API_SPEC.md`, `README.md`, `FEATURES.md`, `TASKS.md`, `archive/TASKS_PHASE_13.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW,BACKEND_RECOMMENDATIONS}.md`를 최종 완료 상태(`OPEN_BACKLOG=0`, `RECENT=5`, 6~7절 `완료(Resolved)`)로 동기화한다.
    - 모든 수정 문서의 UTF-8(No BOM)·CJK/치환문자 0건·양방향 `API_SPEC.md` 정합성 및 `src/main/` 무변경을 확인한다.
  - **실제 결과**:
    - Phase 13 구현 Enum·Flyway `V4`·OCR 폴백 로직 명세 대조 및 `.\gradlew.bat check --no-daemon` 재실행 완료(`80개 클래스 / 352개 테스트 통과`, failures=0, errors=0, skipped=0, Checkstyle 0건).
    - `back` 문서 5종 및 `front/.md/docs/*` 4종(`BACKEND_RECOMMENDATIONS.md` 6~7절 완료 전환 포함) 최종 릴리스 반영 완료(`OPEN_BACKLOG=0`, `RECENT=5`).
  - **검증 범위 및 증거**:
    - `.\gradlew.bat check --no-daemon` `BUILD SUCCESSFUL` (`CLASSES=80 TESTS=352 FAILURES=0 ERRORS=0 SKIPPED=0`).
    - 자동 검증 스크립트로 수정 문서 9종 UTF-8(No BOM)·CJK/U+FFFD 0건·양방향 `API_SPEC.md` 참조 치환 3줄 외 100% 일치·`TASKS.md` `OPEN_BACKLOG=0`/`RECENT=5`·`src/main/` 무변경 확인 완료.
  - **미실행 사항**: 없음.
