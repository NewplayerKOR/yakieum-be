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
