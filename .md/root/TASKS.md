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

현재 진행 중인 작업 없음.

---

## 2. Backlog (대기 중인 작업)

(현재 대기 중인 작업 없음)

---

## 3. Recent Completions (최근 완료 요약)

- [x] `TASK-P20-PM-02` Phase 20 최종 검수, 백엔드·프론트엔드 활성 문서 v2.3.0 최종 완료 동기화 및 릴리스 마감 (완료일: 2026-11-27)
  - 핵심 결과: Phase 20 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 완료 산출물(22개 컨트롤러 72개 API·39개 `ErrorCode`·DTO 4종·계약 22항목)을 최종 검수하고, `SRS.md`/`API_SPEC.md` v2.3.0·`README.md`·`FEATURES.md`·`TASKS.md`·`archive/TASKS_PHASE_20.md` 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 전체를 v2.3.0 완료 상태로 동기화해 Phase 20을 마감함.
  - 검증 범위: PM 독립 Gradle 재검증(JUnit `101개 클래스 / 450개 테스트` 100% 통과, Checkstyle 0건, JaCoCo Line `91.39%` / Instruction `92.59%`, `bootJar` `94.73 MB`), 활성 문서 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`, 양방향 `API_SPEC.md`(`DIFF=6`) 100% 일치, `OPEN_BACKLOG=0`/`RECENT=5` 및 `src/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_20.md](archive/TASKS_PHASE_20.md)

- [x] `TASK-P20-QA-01` Phase 20 회원가입 이메일 인증코드(OTP) 선인증 전체 회귀, `prod`(`SIGNUP_EMAIL_VERIFICATION_REQUIRED=true`) 루프백 SMTP 실기동 스모크 검증 및 `FEATURES.md` 현행화 (완료일: 2026-11-27)
  - 핵심 결과: 독립 Gradle 회귀 재실행 및 Cloud Run 동등 `.properties` 파일 import 격리 환경의 로컬 PostgreSQL 18 + Redis 7 + 루프백 SMTP `prod`(`ddl-auto: validate`, `SIGNUP_EMAIL_VERIFICATION_REQUIRED=true`, `PASSWORD_RESET_MAIL_ENABLED=true`, `EMAIL_VERIFICATION_MAIL_*` 생략 자동 폴백) 실기동 스모크 14개 시나리오(44/44 통과: 미인증 가입 차단 `400`, UTF-8 `약이음 <no-reply@ttagyulab.com>` HTML/Plain 수신, 로그 코드 미노출·수신자 마스킹, 60초 쿨다운 `429`, 5회 오입력 폐기 `400`, 재발송·토큰 발급, 타 이메일 토큰 위조 차단·토큰 보존, 정상 가입 `201`·`GETDEL` 소비, 재사용 차단 `400`, 기가입 `409 USER_EMAIL_DUPLICATED`, SMTP 550 롤백 `502` 및 복구 재발송, `/request` 5/분·`/confirm` 10/분 IP Rate Limit `429`, QA 데이터 잔여 `0`건) 후 `FEATURES.md`를 현행화함.
  - 검증 범위: Checkstyle(`main`/`test`) 0건, JUnit **101개 클래스 / 450개 테스트 100% 통과**(Phase 20 핵심 9개 클래스 전량 통과), JaCoCo Line `91.41%` / Instruction `92.61%` / Branch `72.25%`, `bootJar`(`94.73 MB`), `prod` 루프백 SMTP 실기동 스모크 44/44 통과, `src/` 무변경 및 문서 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료(외부 Resend 실발송은 운영 배포 후 수락 범위).
  - 원문 링크: [TASKS_PHASE_20.md](archive/TASKS_PHASE_20.md)

- [x] `TASK-P20-DEV-01` 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증, Redis 저장소, `Smtp`/`Mock` 발송기, `AuthService` 1회용 토큰 검증 및 Rate Limit 구현 (완료일: 2026-11-27)
  - 핵심 결과: `ErrorCode` 4종(총 39개), `SignupEmailVerificationProperties`(기존 `PASSWORD_RESET_MAIL_*` 자동 폴백·`prod` `required=true`), `RedisSignupEmailVerificationRepository`(쿨다운·일일 10회·Hash 코드/시도 횟수·`GETDEL` 1회용 토큰), `Smtp`/`Mock` 발송기(UTF-8 HTML+Plain·`HtmlUtils.htmlEscape`·Fail-Fast·코드 원문 미로깅), `POST /api/v1/auth/signup/email-verification/{request,confirm}`, `AuthService.signup()` 토큰 검증, `SecurityConfig`·`RateLimitFilter`(`/request` IP 5/분·`/confirm` IP 10/분) 및 `application.yaml`/`.env*`/`DEPLOYMENT_GUIDE.md`를 구현·갱신함.
  - 검증 범위: Checkstyle(`main`/`test`) 0건, JUnit **101개 클래스 / 450개 테스트 100% 통과**(신규 4개 클래스 포함 +23건), JaCoCo Line `91.39%` / Instruction `92.59%` / Branch `72.25%`, `bootJar`(`94.73 MB`), 수정·신설 전체 파일 UTF-8(No BOM)·`U+FFFD=0`·`CJK=0`·시크릿 미노출 확인 완료(실기동 `prod` 스모크·`FEATURES.md` 현행화는 `TASK-P20-QA-01` 인계).
  - 원문 링크: [TASKS_PHASE_20.md](archive/TASKS_PHASE_20.md)

- [x] `TASK-P20-PM-01` Phase 20 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 `SRS.md`/`API_SPEC.md` v2.3.0 개정, Phase 20 WBS 할당 및 프론트엔드 계약 문서 동기화 (완료일: 2026-11-27)
  - 핵심 결과: 사용자 승인 설계(가입 전 6자리 OTP 선인증·Redis 전용 Zero-DB, 기가입 이메일 `409 USER_EMAIL_DUPLICATED` 반환 후 프론트엔드 로그인/비밀번호 찾기 유도, 기존 Resend SMTP 환경변수 자동 폴백 재사용)를 `SRS.md` v2.3.0(`5.20`절) 및 `API_SPEC.md` v2.3.0(`4.1.1`·`4.1.2`절, 신규 `ErrorCode` 4종, 합계 72개 API·39개 `ErrorCode`)에 확정 반영하고, Phase 20 WBS 3건(`DEV-01`, `QA-01`, `PM-02`) 등록 및 `front/.md/docs/{API_SPEC,FRONTEND_HANDOFF,PROJECT_OVERVIEW}.md` 동기화를 완료함.
  - 검증 범위: 수정·신설 문서 전체 UTF-8(No BOM)·`FFFD=0`·`CJK=0`·양방향 `API_SPEC.md` 참조 치환 3줄(`DIFF=6`) 외 100% 일치·`TASKS.md` `OPEN_BACKLOG=3`/`RECENT=5` 및 `src/` 무변경 확인 완료.
  - 원문 링크: [TASKS_PHASE_20.md](archive/TASKS_PHASE_20.md)

- [x] `TASK-P19-QA-01` Phase 19 Cloud Run `/secrets/.env[.properties]` SMTP 바인딩 핫픽스 전체 회귀, 파일 볼륨 경로 `prod` 실기동 스모크 및 `FEATURES.md` 현행화 (완료일: 2026-11-27)
  - 핵심 결과: 독립 Gradle 회귀 재실행 및 OS `SPRING_MAIL_*` 미주입 + `--spring.config.import=file:<임시 .env>[.properties]` 단독 `prod`(`ddl-auto: validate`) 실기동 스모크 4개 시나리오(19/19 통과: 기본 `fromName=약이음` 기동 및 루프백 SMTP `From: 약이음 <no-reply@ttagyulab.com>` UTF-8 깨짐 없음·토큰 확정·탈퇴 정리, `\uXXXX` 커스텀 한글 `fromName=약이음 알림`, `SPRING_MAIL_HOST` 누락 `exit=1` Fail-Fast `SMTP mail host is not configured`, `mail-enabled=false` 호환, 잔여 QA 계정 `0`건) 후 `FEATURES.md`를 현행화함.
  - 검증 범위: Checkstyle(`main`/`test`) 0건, JUnit **97개 클래스 / 427개 테스트 100% 통과**(Phase 19 핵심 4개 클래스 / 17개 테스트 포함), JaCoCo Line `91.38%` / Instruction `92.56%` / Branch `71.89%`, `bootJar`(`94.7 MB`), 파일 import 단독 `prod` 스모크 19/19 통과(`users=0`), `src/` 무변경 및 문서 UTF-8(No BOM)·`FFFD=0`·`CJK=0` 확인 완료.
  - 원문 링크: [TASKS_PHASE_19.md](archive/TASKS_PHASE_19.md)

---

## 4. Phase Archives (Phase별 보관 목록)

- [Phase 01 완료 보관 기록 (TASKS_PHASE_01.md)](archive/TASKS_PHASE_01.md)
- [Phase 02 완료 보관 기록 (TASKS_PHASE_02.md)](archive/TASKS_PHASE_02.md)
- [Phase 03 완료 보관 기록 (TASKS_PHASE_03.md)](archive/TASKS_PHASE_03.md)
- [Phase 04 완료 보관 기록 (TASKS_PHASE_04.md)](archive/TASKS_PHASE_04.md)
- [Phase 05 완료 보관 기록 (TASKS_PHASE_05.md)](archive/TASKS_PHASE_05.md)
- [Phase 06 완료 보관 기록 (TASKS_PHASE_06.md)](archive/TASKS_PHASE_06.md)
- [Phase 07 완료 보관 기록 (TASKS_PHASE_07.md)](archive/TASKS_PHASE_07.md)
- [Phase 08 완료 보관 기록 (TASKS_PHASE_08.md)](archive/TASKS_PHASE_08.md)
- [Phase 09 완료 보관 기록 (TASKS_PHASE_09.md)](archive/TASKS_PHASE_09.md)
- [Phase 10 완료 보관 기록 (TASKS_PHASE_10.md)](archive/TASKS_PHASE_10.md)
- [Phase 11 완료 보관 기록 (TASKS_PHASE_11.md)](archive/TASKS_PHASE_11.md)
- [Phase 12 완료 보관 기록 (TASKS_PHASE_12.md)](archive/TASKS_PHASE_12.md)
- [Phase 13 완료 보관 기록 (TASKS_PHASE_13.md)](archive/TASKS_PHASE_13.md)
- [Phase 14 완료 보관 기록 (TASKS_PHASE_14.md)](archive/TASKS_PHASE_14.md)
- [Phase 15 완료 보관 기록 (TASKS_PHASE_15.md)](archive/TASKS_PHASE_15.md)
- [Phase 16 완료 보관 기록 (TASKS_PHASE_16.md)](archive/TASKS_PHASE_16.md)
- [Phase 17 완료 보관 기록 (TASKS_PHASE_17.md)](archive/TASKS_PHASE_17.md)
- [Phase 18 완료 보관 기록 (TASKS_PHASE_18.md)](archive/TASKS_PHASE_18.md)
- [Phase 19 완료 보관 기록 (TASKS_PHASE_19.md)](archive/TASKS_PHASE_19.md)
- [Phase 20 완료 보관 기록 (TASKS_PHASE_20.md)](archive/TASKS_PHASE_20.md)
