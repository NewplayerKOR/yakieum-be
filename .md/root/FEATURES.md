# FEATURES.md - Feature Registry & Release Notes

[기록 기준]

- 기록 대상: 사용자 또는 클라이언트 관점에서 실제로 구현 및 검증이 완료된 기능을 기록한다. 예정 기능과 미완료 요구사항은 TASKS.md에서 관리한다.
- 현재 명세 유지: 기존 기능을 변경하면 기능 카탈로그의 동작·API 계약·제약·관련 파일을 최신 상태로 갱신한다. 같은 기능의 옛 설명을 계속 덧붙이지 않는다.
- 버그 수정 반영: 버그 수정이라도 사용자 동작·응답·예외 처리 등 공개 계약이 바뀌면 기존 기능 명세와 필요한 변경 요약을 갱신한다. 사용자 동작이나 계약에 영향이 없는 내부 변경은 작업 기록으로 관리한다.
- 제외 대상: 단순 리팩토링·패키지 설치·내부 구현 변경을 별도 사용자 기능으로 등록하지 않는다. 작업 원문·실패 이력·상세 검증 근거는 TASKS.md의 활성 작업 또는 Phase별 완료 보관 기록에 남긴다.
- 검증 범위: 기록한 검증 범위를 넘어 완료를 주장하지 않는다. 개발 자체 검증·독립 QA·배포/운영 여부는 필요한 경우 관련 완료 기록으로 연결해 구분한다.
- 변경 이력: 사용자에게 의미 있는 변경을 짧게 기록한다. 실제로 정한 버전이나 변경 날짜를 사용하고, 작업마다 임의의 릴리스 버전을 만들지 않는다.

---

## 1. Feature Catalog (기능 카탈로그)

| 도메인 / 분류 | 기능명 | 설명 | 엔드포인트 / 컴포넌트 | 주요 파일 | 상태 |
|---|---|---|---|---|---|
| **System / Common** | 서버 헬스체크 API | 서버 구동 상태(`UP`) 및 서비스 식별자(`phill-log-back`)를 표준 `ApiResponse` 규격으로 반환 | `GET /api/health` | `HealthController.java` | 독립 QA 검증 완료 ([TASKS_PHASE_01.md](archive/TASKS_PHASE_01.md)) |
| **System / Common** | 공통 응답 및 전역 예외 처리 | 모든 API의 성공/실패 단일 JSON 포맷(`ApiResponse<T>`, `PageResponse<T>`) 및 26개 표준 `ErrorCode` 기반 예외 응답 제공 | `GlobalExceptionHandler`, `ApiResponse`, `ErrorCode` | `ApiResponse.java`, `PageResponse.java`, `ErrorCode.java`, `GlobalExceptionHandler.java` | 독립 QA 검증 완료 ([TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)) |
| **Auth & User** | 이메일 회원가입 및 기본 프로필 자동 생성 | 이메일·비밀번호(`BCrypt`)로 회원을 생성하고 기본 본인(`SELF`) 프로필을 자동 생성한 뒤 Access Token과 `HttpOnly` Refresh Token 쿠키를 발급 | `POST /api/v1/auth/signup` | `AuthController.java`, `AuthService.java`, `SecurityConfig.java` | 독립 QA 검증 완료 ([TASKS_PHASE_02.md](archive/TASKS_PHASE_02.md)) |
| **Auth & User** | 이메일 로그인 및 토큰 재발급·로그아웃 | 이메일 로그인, Redis 기반 Refresh Token 회전(Rotation) 재발급, 로그아웃 시 Redis Refresh Token 폐기·Access Token 즉시 `401` 무효화(`TokenRevocationService`) 및 쿠키 즉시 만료(`Max-Age=0`) 처리 | `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `POST /api/v1/auth/logout` | `AuthController.java`, `AuthService.java`, `JwtTokenProvider.java`, `RedisRefreshTokenRepository.java`, `TokenRevocationService.java` | 독립 QA 검증 완료 ([TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)) |
| **Auth & User** | 카카오/구글 OAuth2 소셜 로그인 | 프론트엔드 인가 코드(`authorizationCode`)로 카카오/구글 사용자 정보를 조회하고 미가입 회원은 기본 `SELF` 프로필과 함께 자동 가입 처리 후 JWT 및 `HttpOnly` Refresh 쿠키 발급 | `POST /api/v1/auth/oauth2/{provider}` | `AuthController.java`, `AuthService.java`, `KakaoOAuth2Client.java`, `GoogleOAuth2Client.java` | 독립 QA 검증 완료 ([TASKS_PHASE_02.md](archive/TASKS_PHASE_02.md)) |
| **Auth & User** | 내 계정 정보 조회·수정, 비밀번호 변경 및 회원탈퇴 | 인증된 사용자의 계정 정보(`email`, `name`, `authProvider`, `pushEnabled`, `timezone`) 조회·부분 수정, `LOCAL` 계정 비밀번호 변경(현재 비밀번호 검증·`BCrypt` 해시 갱신·기존 Refresh/Access Token 즉시 무효화) 및 회원탈퇴(옵션 A Hard Delete: 타인 프로필 `IntakeLog.checkedByUser = NULL` 이력 보존 → 소유 프로필 하위 데이터 연쇄 삭제 → 공유·푸시 구독·`notification_logs`·회원 물리 삭제, Access/Refresh Token 즉시 무효화 및 쿠키 만료) 제공 | `GET /api/v1/users/me`, `PATCH /api/v1/users/me`, `PATCH /api/v1/users/me/password`, `DELETE /api/v1/users/me` | `UserController.java`, `UserService.java`, `User.java`, `UserPasswordChangeRequest.java`, `UserWithdrawRequest.java`, `TokenRevocationService.java` | 독립 QA 검증 완료 ([TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)) |
| **Profile & Share** | 다중 복용 대상자 프로필 CRUD 및 생활 슬롯 설정 | 본인·부모님·자녀 등 복용 대상자별 프로필 생성, 소유+공유 프로필 목록 조회, 상세 조회, 임신·수유 여부(`pregnantOrNursing`)·생활 시간대 슬롯(`morning`, `lunch`, `dinner`, `bedtime`) 및 미복용 유예 시간(`missedThresholdMinutes`) 수정, 삭제(기본 `SELF` 삭제 차단) 및 권한 검증(`ProfileAccessValidator`) 제공 | `POST /api/v1/profiles`, `GET /api/v1/profiles`, `GET /api/v1/profiles/{profileId}`, `PATCH /api/v1/profiles/{profileId}`, `DELETE /api/v1/profiles/{profileId}` | `ProfileController.java`, `ProfileService.java`, `ProfileAccessValidator.java`, `Profile.java` | 독립 QA 검증 완료 ([TASKS_PHASE_05.md](archive/TASKS_PHASE_05.md)) |
| **Profile & Share** | 보호자 간 프로필 공유 초대 코드 및 권한 관리 | 초대 코드(`PL-XXXX-XXXX`) 발급·수락, 공유 보호자 목록 조회, 공유 권한(`CAREGIVER_EDITOR`, `VIEWER`) 및 미복용 알림 수신 여부(`receiveMissedAlert`) 수정, 공유 회수/나가기(`REVOKED`) 제공 | `POST /api/v1/profiles/{profileId}/shares/invite`, `POST /api/v1/profiles/shares/accept`, `GET /api/v1/profiles/{profileId}/shares`, `PATCH /api/v1/profiles/{profileId}/shares/{shareId}`, `DELETE /api/v1/profiles/{profileId}/shares/{shareId}` | `ProfileShareController.java`, `ProfileShareService.java` | 독립 QA 검증 완료 ([TASKS_PHASE_02.md](archive/TASKS_PHASE_02.md)) |
| **Public Drug Search** | 다중 식약처 API 3단계 선택적 조회·DUR 8종 병렬화·SWR 캐싱 및 맞춤형 DUR 경보 | `JdkClientHttpRequestFactory`(HTTP/2 Keep-Alive 커넥션 풀, `connect 2000ms / read 3500ms`) 기반 식약처 허가정보·`e약은요`·DUR 8종(Virtual Threads 8종 동시 병렬 호출·`numOfRows` `100` vs `10` 차등 경량화·부분 폴백) 연동, Tier 1 검색 요약·이미지 선캐싱(`DrugCache.isLightweightSummary`) → Tier 2 경량 동기화 → Tier 3 상세 본문 지연 로드, 만료 캐시 Stale-While-Revalidate(SWR 즉시 반환 + 백그라운드 비동기 갱신·중복 방지) 및 맞춤형 주의 배지(`warnings`, 상담 권고 문구) 생성 | `GET /api/v1/drugs/search`, `GET /api/v1/drugs/{itemSeq}` | `DrugController.java`, `DrugService.java`, `MfdsPermitClient.java`, `MfdsEasyDrugClient.java`, `MfdsDurClient.java`, `MfdsResponseSupport.java`, `MfdsXmlDocParser.java`, `DrugSafetyWarningEvaluator.java`, `DrugCache.java`, `DrugDurCache.java` | 독립 QA 검증 완료 ([TASKS_PHASE_07.md](archive/TASKS_PHASE_07.md)) |
| **Medication** | 프로필별 복용 약물 CRUD, 그룹화(`groupName`), Tier 2 경량·병렬 DUR 일괄 사전 체크 및 잔여 수량 경고 | 공공데이터 연동 약품(`itemSeq`, Tier 2 경량 요약+DUR 선택 동기화로 장문 XML·`e약은요` 생략) 또는 수기 입력 약물/영양제 등록, 약물 그룹(`groupName` 최대 50자, `""` 해제), `activeOnly`·`groupName` 필터 및 고유 그룹 목록 조회(`/medications/groups`), 잔여 3회분 이하 경고(`lowStockWarning`), 등록/목록/상세/수정 전체 경로 활성 약물 간 DUR 교차 경고 연동(`warnings`, 필터 무관 전체 활성 풀 평가), 다건 일괄 DUR 사전 점검(`dur-check`: 배치 캐시 조회 + 미캐시 후보 Virtual Threads 동시 병렬 경량 동기화 + 신규 간·기존 활성 약물 충돌 + `consultationNotice`) 및 Soft Delete(연결 스케줄 비활성화) 제공 | `POST /api/v1/profiles/{profileId}/medications`, `POST /api/v1/profiles/{profileId}/medications/dur-check`, `GET /api/v1/profiles/{profileId}/medications`, `GET /api/v1/profiles/{profileId}/medications/groups`, `GET /api/v1/profiles/{profileId}/medications/{medicationId}`, `PATCH /api/v1/profiles/{profileId}/medications/{medicationId}`, `DELETE /api/v1/profiles/{profileId}/medications/{medicationId}` | `MedicationController.java`, `MedicationService.java`, `Medication.java`, `MedicationRepository.java`, `MedicationResponse.java`, `MedicationDurCheckRequest.java`, `MedicationDurCheckResponse.java` | 독립 QA 검증 완료 ([TASKS_PHASE_07.md](archive/TASKS_PHASE_07.md)) |
| **IntakeSchedule** | 하이브리드 복약 스케줄 단건·일괄 생성, 조회·수정·비활성화 및 당일 로그 즉시 보정 | 생활 슬롯(`TIME_SLOT` + 식전 `-30분`/식후 `+30분`), 절대 시각(`EXACT_TIME`), 시간 간격(`INTERVAL_HOURS`) 스케줄 `plannedTime` 자동 산출 및 요일 필터 검증, 복수 시간대·다건(`1`~`30`건) 단일 트랜잭션 일괄 등록(`/schedules/batch`, 실패 시 전체 롤백), 응답 `medicationGroupName` 포함 및 생성·수정·비활성화 시 당일 `IntakeLog`(`PENDING`) 즉시 보정·정리 제공 | `POST /api/v1/profiles/{profileId}/schedules`, `POST /api/v1/profiles/{profileId}/schedules/batch`, `GET /api/v1/profiles/{profileId}/schedules`, `PATCH /api/v1/profiles/{profileId}/schedules/{scheduleId}`, `DELETE /api/v1/profiles/{profileId}/schedules/{scheduleId}` | `IntakeScheduleController.java`, `IntakeScheduleService.java`, `ScheduleTimeCalculator.java`, `IntakeScheduleBatchCreateRequest.java`, `IntakeScheduleBatchCreateResponse.java`, `IntakeScheduleResponse.java` | 독립 QA 검증 완료 ([TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)) |
| **IntakeLog** | 일자별 복약 체크리스트 조회, 단건·일괄(`batch-status`) 상태 전이, 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT`), 오프라인 큐 재전송(`Option 2-B`) 및 다시 알림(Snooze) | 일자별 체크리스트 조회(`medicationGroupName` 포함, On-Demand 보정 생성 및 상태 요약 집계), 단건 및 다건(`1`~`30`건 `batch-status`: 중복 ID 자동 제거·기 동일 상태 `alreadyUpdated = true` 멱등 건너뜀·미존재/타 프로필 `404` 전체 롤백) 복용 완료(`TAKEN`)·건너뜀(`SKIPPED`)·체크 취소(`PENDING` 롤백) 시 `checkedByUser` 기록 및 `Medication.remainingQuantity` 자동 차감/복원, 단건·일괄 `TAKEN` 신규 전이 시 체크 본인을 제외한 소유자 및 `receiveMissedAlert = true` 보호자에게 `CAREGIVER_TAKEN_ALERT` 비동기 Web Push 발송, 오프라인 복약 체크 큐(`Option 2-B`) 재전송 시 과거 `actualTakenAt` 타임스탬프 보존·`MISSED → TAKEN`/`SKIPPED` 복구 전이 및 단건 동일 상태 중복 재전송 `400 INTAKE_INVALID_STATUS_TRANSITION` 수량 보호, 다시 알림(`SNOOZED`: 10분/30분, 최대 3회 제한) 제공 | `GET /api/v1/profiles/{profileId}/intake-logs`, `PATCH /api/v1/profiles/{profileId}/intake-logs/{logId}/status`, `PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status`, `POST /api/v1/profiles/{profileId}/intake-logs/{logId}/snooze` | `IntakeLogController.java`, `IntakeLogService.java`, `IntakeLogRepository.java`, `DailyIntakeChecklistResponse.java`, `IntakeLogItemResponse.java`, `IntakeBatchStatusUpdateRequest.java`, `IntakeBatchStatusUpdateResponse.java`, `IntakeBatchStatusItemResponse.java` | 독립 QA 검증 완료 ([TASKS_PHASE_08.md](archive/TASKS_PHASE_08.md)) |
| **Notification** | PWA Web Push 구독 관리 및 Virtual Threads 비동기 알림 발송 | PWA 단말 Web Push 구독(`endpoint`, `p256dh`, `auth`) 등록(Upsert)·해제(멱등 비활성화) API, 트랜잭션 `AFTER_COMMIT` 분리 및 Java 25 Virtual Threads 기반 비동기 병렬 알림 발송(`VapidWebPushSender` / 로컬 `MockWebPushSender`), `404`/`410` 만료 구독 벌크 비활성화 제공 | `POST /api/v1/notifications/subscriptions`, `DELETE /api/v1/notifications/subscriptions` | `NotificationController.java`, `PushSubscriptionService.java`, `WebPushNotificationService.java`, `WebPushEventListener.java`, `VapidWebPushSender.java`, `MockWebPushSender.java` | 독립 QA 검증 완료 ([TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)) |
| **Notification** | 알림 세부 수신 설정·방해 금지 시간(`F8`) 및 인앱 알림 이력함(`F6`) | 알림 유형별 수신 토글(`receiveIntakeReminder`, `receiveMissedAlert`, `receiveCaregiverTakenAlert`, `receiveLowStockAlert`) 및 `User.timezone` 기반 방해 금지 시간(자정 경계·주간 구간, Web Push 억제 + 인앱 `NotificationLog` 보존) 조회·부분 수정, 인앱 알림 이력 최신순 페이징(`unreadOnly`, `size` 최대 50)·미읽음 건수 조회, 단건 읽음(타인/미존재 `404 NOTIFICATION_NOT_FOUND`, 기 읽음 멱등 `200`)·전체 일괄 읽음(`updatedCount`) 및 매일 `03:00 KST` 30일 경과 이력 자동 정리 제공 | `GET /api/v1/notifications/preferences`, `PATCH /api/v1/notifications/preferences`, `GET /api/v1/notifications`, `PATCH /api/v1/notifications/{notificationId}/read`, `PATCH /api/v1/notifications/read-all` | `NotificationController.java`, `NotificationPreferenceService.java`, `NotificationHistoryService.java`, `NotificationLog.java`, `NotificationLogRepository.java`, `IntakeReminderScheduler.java` | 독립 QA 검증 완료 ([TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)) |
| **Dashboard** | 가족 전체 오늘 복약 대시보드 통합 조회(`F7`) | 인증 사용자의 소유(`OWNER`)·공유 수락(`ACCEPTED`) 전체 프로필(`SELF` 소유 우선 → 기타 소유 `id` 오름차순 → 공유 `id` 오름차순, `PENDING`/`REVOKED` 제외)에 대해 당일 On-Demand `IntakeLog` 보정 및 상태별 건수·`adherenceRate`·`nextPendingTime`·`lowStockMedicationCount`(잔여 3회분 이하 활성 약물 수)·최상위 합산(`totalProfiles`, `totalPendingCount`, `totalMissedCount`, `unreadNotificationCount`)을 단일 요청으로 집계 반환 | `GET /api/v1/dashboard/today` | `DashboardController.java`, `DashboardService.java`, `DashboardTodayResponse.java`, `DashboardProfileSummaryResponse.java` | 독립 QA 검증 완료 ([TASKS_PHASE_09.md](archive/TASKS_PHASE_09.md)) |
| **Scheduler** | 자정 로그 선생성, 그룹/묶음 정시·Snooze 복약 알림 및 미복용(`MISSED`) 자동 판정·보호자 케어 알림 | Redis 분산 락(`SET NX EX` + Lua 해제) 기반 다중 인스턴스 중복 방지, 자정(`00:00 KST`) 일일 `IntakeLog` 선생성, 1분 주기 정시/Snooze 알림 및 유예 시간(`missedThresholdMinutes`) 경과 시 `MISSED` 전환·보호자 케어 알림(`receiveMissedAlert=true`) 발송 시 `Medication.groupName` 기반 문구(`"[그룹명 · 약품명]"`)·동시간대 프로필+그룹 묶음(`"[그룹명 · 대표약품명 외 N건]"`, 미분류 개별 발송) 및 `sw.js` 호환 확장 페이로드(`intakeLogId`, `intakeLogIds`, `count`, `groupName`) 적용 | `IntakeReminderScheduler`, `IntakeNotificationBatchService`, `RedisSchedulerLockManager` | `IntakeReminderScheduler.java`, `IntakeNotificationBatchService.java`, `RedisSchedulerLockManager.java`, `SchedulingConfig.java` | 독립 QA 검증 완료 ([TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)) |
| **Statistics** | 월간 복약 캘린더 요약 및 기간별 복약 순응도 통계 리포트 | 해당 월 1일~말일 일자별 복약 건수·달성률·배지(`ALL_TAKEN`, `PARTIAL`, `HAS_MISSED`, `NONE`) 캘린더 요약 및 지정 기간(`startDate`~`endDate`) 전체·약물별(`groupName` 포함) 복약 순응도(`adherenceRate`) 통계 제공 | `GET /api/v1/profiles/{profileId}/intake-logs/calendar`, `GET /api/v1/profiles/{profileId}/statistics/adherence` | `IntakeLogController.java`, `IntakeStatisticsController.java`, `IntakeStatisticsService.java`, `MedicationAdherenceResponse.java` | 독립 QA 검증 완료 ([TASKS_PHASE_06.md](archive/TASKS_PHASE_06.md)) |

---

## 2. Changelog (변경 이력)

### 2026-11-19

- `TASK-P09-PM-02`: Phase 09 가족 돌봄·알림 인프라 고도화(F6 인앱 알림 이력함·F7 가족 전체 오늘 대시보드·F8 방해 금지 시간/세부 설정), 트랜잭션/배치/인덱스 최적화(`DEV-03`~`DEV-04`), 보안 고도화(`DEV-05`: CORS·Access Token 즉시 무효화·Rate Limiting) 및 운영·CI 인프라(`QA-02`~`QA-03`: Flyway·Actuator/Micrometer·멀티스테이지 Dockerfile·JaCoCo/Checkstyle) 완료 산출물 최종 검수, 48개 API 명세·`README.md` 릴리스 반영 및 프론트엔드 전달 문서(`front/.md/docs/*`) 최종 동기화 완료.
- `TASK-P09-QA-03`: 프로덕션 멀티스테이지 `Dockerfile`(JDK 25 → JRE 25 non-root `app`, `HEALTHCHECK`) 및 CI JaCoCo(`Line 91.93%`)·Checkstyle(0건)·`docker-build-verify` 품질 게이트 구축 완료.
- `TASK-P09-QA-02`: 운영 DB 마이그레이션 Flyway(`V1__init.sql`, `V2__add_drug_caches_pg_trgm_index.sql`, `baseline-on-migrate: true`) 및 Spring Boot Actuator·Micrometer/Prometheus 관측성(내부망 CIDR 보안 경계, HikariCP·식약처 API·SWR 메트릭) 구축·검증(`60개 클래스 / 279개 테스트`) 완료.
- `TASK-P09-QA-01`: Phase 09 방해 금지 시간·알림 세부 수신 설정(`F8`), 인앱 알림 이력함(`F6`), 가족 전체 오늘 복약 대시보드(`F7`) 및 Phase 09 최적화·보안 고도화(`DEV-01`~`DEV-05`) 통합 E2E 회귀 검증(`59개 클래스 / 275개 테스트`, 독립 QA 테스트 `Phase09QaEndToEndVerificationTest` 신설), 로컬 PostgreSQL 18 `ddl-auto: update`·`pg_trgm` GIN 인덱스·Redis 라이브 스모크 검증 완료.
- `TASK-P09-DEV-05`: 환경변수 기반 CORS(`CORS_ALLOWED_ORIGINS`), 로그아웃·비밀번호 변경·회원탈퇴 직후 Access Token 즉시 `401` 무효화(`TokenRevocationService`) 및 핵심 API(`/auth/login`, `/auth/signup`, `/drugs/search`) Redis 고정 윈도우 Rate Limiting(`429 Too Many Requests`) 구현 완료.
- `TASK-P09-DEV-02`: 가족 전체 오늘 복약 대시보드 통합 조회 API(`GET /api/v1/dashboard/today`, N+1 방지 일괄 조회·On-Demand 당일 보정·정렬·`nextPendingTime`·`lowStockMedicationCount`·`unreadNotificationCount`) 구현 완료.
- `TASK-P09-DEV-01`: 알림 세부 수신 설정·방해 금지 시간(`GET`/`PATCH /api/v1/notifications/preferences`), 인앱 알림 이력함(`GET /api/v1/notifications`, `PATCH .../read`, `PATCH .../read-all`, `03:00 KST` 30일 정리 스케줄러, 회원탈퇴 연쇄 삭제) 및 `ErrorCode.NOTIFICATION_NOT_FOUND`(총 26개) 구현 완료.
- `TASK-P08-PM-02`: Phase 08 계정 라이프사이클 완성(회원탈퇴 옵션 A·비밀번호 변경), 일괄 복약 상태 체크(`batch-status`) 및 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT`) 완료 산출물 검수, 42개 API 명세·`README.md` 릴리스 반영 및 프론트엔드 전달 문서(`front/.md/docs/*`, `BACKEND_RECOMMENDATIONS.md` 4절 `완료(Resolved)` 전환 포함) 최종 동기화 완료.
- `TASK-P08-QA-01`: Phase 08 `LOCAL` 비밀번호 변경(기존 세션 무효화), 회원탈퇴(옵션 A Hard Delete + 양방향 FK 정리·타인 프로필 `checkedByUser = NULL` 이력 보존·동일 이메일/소셜 계정 재가입), 일괄 복약 상태 체크(`PATCH .../intake-logs/batch-status` 1~30건 경계·중복 ID 제거·기 동일 상태 `alreadyUpdated = true` 멱등 건너뜀·수량 정합성·타 프로필/미존재 `404` 전체 롤백·RBAC) 및 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT` 수신자 정밀 필터링·단건/묶음 페이로드) 통합 E2E 회귀 검증(`46개 클래스 / 227개 테스트`) 완료.
- `TASK-P08-DEV-02`: 다건 일괄 복약 상태 체크(`PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status`, `1`~`30`건 원자적 트랜잭션 및 멱등 건너뜀) 및 단건·일괄 `TAKEN` 신규 전이 시 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT` 비동기 Web Push) 구현 완료.
- `TASK-P08-DEV-01`: 회원탈퇴(`DELETE /api/v1/users/me`, 옵션 A Hard Delete + 타인 프로필 `IntakeLog.checkedByUser = NULL` 해제 및 소유 데이터 연쇄 삭제), `LOCAL` 비밀번호 변경(`PATCH /api/v1/users/me/password`, `BCrypt` 해시 갱신 및 Redis Refresh Token 폐기) 및 25개 표준 `ErrorCode` 카탈로그 확장 구현 완료.

### 2026-11-18

- `TASK-P08-PM-01`: 계정 라이프사이클 완성(회원탈퇴 옵션 A·비밀번호 변경), 일괄 복약 상태 체크(`batch-status`) 및 가족 대리 복약 완료 실시간 알림(`CAREGIVER_TAKEN_ALERT`) 기획, `SRS.md`·`API_SPEC.md` v1.4.0(42개 엔드포인트, 25개 `ErrorCode`) 개정 및 Phase 08 WBS 등록 완료.

### 2026-11-15

- `TASK-P07-PM-02`: Phase 07 오프라인·서버 장애 가용성 및 식약처 외부 OpenAPI 3단계 선택적 조회·병렬화 완료 산출물 검수, `API_SPEC.md`·`README.md` 릴리스 반영 및 프론트엔드 전달 문서(`front/.md/docs/*`, `BACKEND_RECOMMENDATIONS.md` 4절 `완료(Resolved)` 전환 포함) 최종 동기화 완료.
- `TASK-P07-QA-01`: Phase 07 의약품 3단계 선택적 조회(Tier 1 검색 요약 선캐싱 → Tier 2 다건 `dur-check`·약물 등록 경량 병렬화 → Tier 3 상세 지연 로드), DUR 8종 Virtual Threads 동시 병렬화, 만료 캐시 SWR 즉시 반환·백그라운드 비동기 갱신·In-Flight 중복 방지·장애 폴백, Graceful Shutdown(`20s`)·타임아웃 설정 및 오프라인 복약 체크 큐(`Option 2-B`) 재전송 E2E 회귀 검증(`45개 클래스 / 212개 테스트`) 및 로컬 PostgreSQL·Redis 연동 실서버 스모크 검증 완료.
- `TASK-P07-DEV-03`: Graceful Shutdown(`20s`), Redis(`500ms/1000ms`)·식약처 3종 API(`2000ms/3500ms`) 타임아웃 가드 설정 및 오프라인 복약 체크 큐(`Option 2-B`) 재전송 호환 검증 테스트 보강 완료.
- `TASK-P07-DEV-02`: 의약품 3단계 선택적 조회(Tier 1 검색 요약 선캐싱 · Tier 2 `dur-check`/등록 경량·다건 병렬화 · Tier 3 상세 지연 로드) 및 만료 캐시 Stale-While-Revalidate(SWR) 구현 완료.
- `TASK-P07-DEV-01`: 식약처 OpenAPI `JdkClientHttpRequestFactory`(HTTP/2 Keep-Alive 커넥션 풀) 전환, `MfdsDurClient` 8종 Virtual Threads 완전 병렬화·부분 폴백 및 `numOfRows`(`100` vs `10`) 차등 경량화 구현 완료.
- `TASK-P07-PM-01`: 오프라인·서버 장애 가용성(`Option 2-A + 2-B`) 및 식약처 외부 OpenAPI 3단계 선택적 조회·병렬화(`Option 3-A`) 아키텍처 기획, `SRS.md`·`API_SPEC.md` v1.3.0 개정 및 Phase 07 WBS 등록 완료.

### 2026-11-14

- `TASK-P06-PM-02`: Phase 06 약물 그룹화·묶음 Web Push·일괄 스케줄 등록 완료 산출물 검수, 39개 API 명세 실제 구현 정합성 확정, `FEATURES.md`·`README.md` 릴리스 반영 및 프론트엔드 전달 문서(`BACKEND_RECOMMENDATIONS.md` `완료(Resolved)` 전환 포함) 최종 동기화 완료.
- `TASK-P06-QA-01`: Phase 06 약물 `groupName` CRUD/필터/DUR 교차경고/고유 목록·응답 전파, 3종 Web Push 동시간대·그룹 묶음 발송 및 `sw.js` 호환 페이로드, `/schedules/batch` 30건 경계·원자적 롤백·RBAC E2E 회귀 검증(`44개 클래스 / 200개 테스트`) 및 PostgreSQL `ddl-auto: update` 무손실 기동 검증 완료.
- `TASK-P06-DEV-03`: 복수 시간대·다건 스케줄 원자적 일괄 등록 API(`POST /api/v1/profiles/{profileId}/schedules/batch`, 1~30건 단일 `@Transactional` 검증 및 당일 `IntakeLog` 보정) 구현 완료.
- `TASK-P06-DEV-02`: 정시·Snooze·보호자 미복용 3종 Web Push 알림의 `Medication.groupName` 문구 표기, 동시간대 프로필+그룹 단위 묶음 발송(미분류 개별 발송, `instructionsMemo` 미노출) 및 `sw.js` 호환 확장 페이로드 구현 완료.
- `TASK-P06-DEV-01`: `Medication.groupName`(`VARCHAR(50)`, `idx_medications_profile_active_group`) 모델·CRUD·`""` 그룹 해제·`?groupName=` 필터·고유 그룹 목록(`GET .../medications/groups`) 및 스케줄·체크리스트·통계 DTO 전파 구현 완료.
- `TASK-P06-PM-01`: 프론트엔드 권장 사항([BACKEND_RECOMMENDATIONS.md](file:///C:/dev/work/phil-log/front/.md/docs/BACKEND_RECOMMENDATIONS.md)) 수용 및 Phase 06 도메인·API 사전 계약 명세(`SRS.md`·`API_SPEC.md` v1.2.0)·WBS 등록 완료.

### 2026-11-13

- `TASK-P05-PM-02`: Phase 05 다중 식약처 API·DUR 고도화 완료 산출물 검수, 37개 API 명세 정합성 보완, `FEATURES.md` 기능 카탈로그·`README.md` 릴리스 반영 및 프론트엔드 전달 문서(`front/.md/docs/*`) 최종 동기화 완료.
- `TASK-P05-QA-01`: 다중 식약처 OpenAPI(`e약은요` + 제품 허가정보 + DUR 9종) 통합 검색/Redis 캐시/하이브리드 동기화, `Profile.pregnantOrNursing` 임부금기(`DANGER`), 활성 약물·후보군 `POST .../medications/dur-check` 교차검증, 기존 `phillog` DB DDL 호환(`DEV-04`) 및 비표준 게이트웨이 JSON `502` 격리(`DEV-05`) E2E 회귀 검증 완료.
- `TASK-P05-DEV-05`: 식약처 OpenAPI 비표준 게이트웨이 JSON 응답의 빈 결과(`404`) 오분류 방지 방어 강화(`MfdsResponseSupport`) 및 불필요한 `drug_dur_caches` 시퀀스 선점 차단 완료.
- `TASK-P05-DEV-04`: `Profile.pregnantOrNursing` 및 `DrugCache.dataSource` DB `@ColumnDefault` 보강으로 기존 데이터 보유 PostgreSQL `ddl-auto: update` 무중단 호환성 확보 완료.
- `TASK-P05-DEV-03`: 검색 필터(`etcOtc`, `includeCanceled`) 확장, `Medication` 등록/목록/상세/수정 전체 경로 활성 약물 간 DUR 교차 경고 배치 연동 및 다건 사전 체크 API(`POST .../medications/dur-check`) 구현 완료.
- `TASK-P05-DEV-02`: `DrugCache`·`DrugDurCache`(JSONB) 하이브리드 동기화(Java 25 Virtual Threads 병렬 호출·부분 폴백), Redis 6시간 검색 캐싱 및 7종 DUR+알레르기 교차 검증 엔진(`DrugSafetyWarningEvaluator`) 구현 완료.
- `TASK-P05-DEV-01`: `Profile.pregnantOrNursing` 확장 및 식약처 제품 허가정보(`DrugPrdtPrmsnInfoService08`)·DUR(`DURPrdlstInfoService03`) OpenAPI 클라이언트·XML `<DOC>` 파서(`MfdsXmlDocParser`) 구현 완료.
- `TASK-P05-PM-01`: 다중 식약처 OpenAPI(`DrugPrdtPrmsnInfoService08`, `DURPrdlstInfoService03`) Swagger 명세 확인, `SRS.md`/`API_SPEC.md` v1.1.0 개정 및 Phase 05 WBS·프론트엔드 전달 문서 초기 동기화 완료.
- `TASK-P04-PM-01`: Phase 01~04 전체 20개 완료 산출물·보관 원문 전수 검수 및 백엔드 MVP 기능 카탈로그(`FEATURES.md`) 릴리스 반영 완료.
- `TASK-P04-QA-01`: PWA Web Push 구독·Virtual Threads 비동기 발송(`GONE` 만료 구독 비활성화 포함), 자정 선생성·정시/Snooze 알림·유예 시간 경과 `MISSED` 자동 전환 및 보호자 케어 알림 필터링, 월간 캘린더·순응도 통계 정합성 및 Phase 01~04 전체 E2E 회귀 검증 완료.
- `TASK-P04-DEV-03`: 프로필별 월간 복약 캘린더 요약(`GET .../intake-logs/calendar`) 및 기간별 전체·약물별 복약 순응도 통계 리포트(`GET .../statistics/adherence`) API 구현 완료.
- `TASK-P04-DEV-02`: Redis 분산 락 기반 자정(`00:00`) 일일 `IntakeLog` 선생성, 1분 주기 정시/Snooze 복약 알림 및 유예 시간 경과 시 `MISSED` 자동 전환·보호자 케어 알림 스케줄러 구현 완료.
- `TASK-P04-DEV-01`: PWA Web Push 구독 등록/해제 API(`POST`/`DELETE /api/v1/notifications/subscriptions`), Java 25 Virtual Threads 기반 비동기 알림 발송 서비스(`WebPushNotificationService`), VAPID/Mock 발송기 및 만료 구독 자동 비활성화 구현 완료.

### 2026-11-10

- `TASK-P03-QA-01`: 식약처 OpenAPI 캐싱(`DrugCache` JSONB)·Stale 캐시 장애 폴백·미캐싱 `502` 예외 응답, 하이브리드 복약 스케줄 4종 시각 산출, `IntakeLog` 3단계 상태 전이(`PENDING`/`SNOOZED`/`TAKEN`/`SKIPPED`) 및 잔여 수량 차감/복원, `VIEWER` 쓰기 차단(`403`) 통합 QA 검증 완료.
- `TASK-P03-DEV-04`: 일자별 복약 체크리스트(`IntakeLog`) On-Demand 보정 조회, 복용 완료(`TAKEN`)·건너뜀(`SKIPPED`)·취소 롤백(`PENDING`) 상태 전이 및 약물 잔여 수량 차감/복원, 다시 알림(Snooze: 10분/30분, 최대 3회 제한) API 구현 완료.
- `TASK-P03-DEV-03`: 하이브리드 복약 스케줄(`IntakeSchedule`: `TIME_SLOT` 식전/식후 오프셋, `EXACT_TIME`, `INTERVAL_HOURS`) 생성·조회·수정·비활성화 API 및 당일 `IntakeLog`(`PENDING`) 즉시 보정/동기화/정리 구현 완료.
- `TASK-P03-DEV-02`: 프로필별 복용 약물(`Medication`) CRUD, 잔여 수량 부족 경고(`lowStockWarning`), 프로필 맞춤형 주의 배지(`warnings`) 연동 및 연결 스케줄 Soft Delete 비활성화 API 구현 완료.
- `TASK-P03-DEV-01`: 식약처 'e약은요' 공공데이터 OpenAPI 연동(`@HttpExchange`), `DrugCache`(JSONB) 로컬 캐싱/폴백, 프로필 맞춤형 주의 배지(`warnings`) 평가기 및 의약품 검색·상세 조회 API 구현 완료.
- `TASK-P02-QA-01`: 인증(JWT/OAuth2) 및 다중 프로필·공유 권한(RBAC: `OWNER`, `CAREGIVER_EDITOR`, `VIEWER`, 제3자 `403 FORBIDDEN` 차단) E2E 통합 테스트 검증 완료.

### 2026-11-09

- `TASK-P02-DEV-04`: 보호자 간 프로필 공유(`ProfileShare`) 초대 코드 발급·수락, 공유 보호자 목록 조회, 권한(`CAREGIVER_EDITOR`/`VIEWER`) 및 미복용 알림 설정 수정, 공유 회수/나가기 API 구현 완료.
- `TASK-P02-DEV-03`: 다중 복용 대상자 프로필(`Profile`) CRUD, 생활 시간대 슬롯(`morning`, `lunch`, `dinner`, `bedtime`) 기준 시각 설정 API 및 프로필 접근 권한 검증기(`ProfileAccessValidator`) 구현 완료.
- `TASK-P02-DEV-02`: 카카오(`KAKAO`) 및 구글(`GOOGLE`) OAuth2 인가 코드 교환 소셜 로그인 API(`POST /api/v1/auth/oauth2/{provider}`) 및 미가입자 자동 회원가입(기본 `SELF` 프로필 생성) 구현 완료.
- `TASK-P02-DEV-01`: Stateless JWT 기반 Spring Security 7 인증/인가 필터 체인, Redis Refresh Token 회전(Rotation), 이메일 회원가입(기본 `SELF` 프로필 자동 생성)·로그인·토큰 재발급·로그아웃 및 내 계정 조회/수정 API 구현 완료.
- `TASK-P01-QA-01`: 로컬 컨테이너 인프라(`docker-compose.yml`), GitHub Actions CI(`.github/workflows/ci.yml`) 구축 및 헬스체크/전역 예외 처리 통합 QA 검증 완료.
- `TASK-P01-DEV-01`: 시스템 헬스체크 API(`GET /api/health`), 공통 응답 래퍼(`ApiResponse<T>`, `PageResponse<T>`), 공통 감사 엔티티(`BaseTimeEntity`) 및 전역 예외 처리기(`GlobalExceptionHandler`) 구현 완료.

### v0.0.0 (초기화)

- 프로젝트 기본 거버넌스 및 문서 구조 생성 완료.
