# 약이음 (yakieum) REST API 상세 명세서 (API_SPEC)

- **문서 버전**: v2.3.0 (Phase 01~19 완료 · Phase 20 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 계약 반영, 구현 예정)
- **작성일**: 2026-11-09 (최종 개정: 2026-11-27)
- **관련 작업 ID**: `TASK-P02-PM-01`, `TASK-P05-PM-01`, `TASK-P05-PM-02`, `TASK-P06-PM-01`, `TASK-P06-PM-02`, `TASK-P07-PM-01`, `TASK-P07-PM-02`, `TASK-P08-PM-01`, `TASK-P08-PM-02`, `TASK-P09-PM-01`, `TASK-P09-PM-02`, `TASK-P10-PM-01`, `TASK-P10-PM-02`, `TASK-P11-PM-01`, `TASK-P11-PM-02`, `TASK-P12-PM-01`, `TASK-P12-PM-02`, `TASK-P13-PM-01`, `TASK-P13-PM-02`, `TASK-P14-PM-01`, `TASK-P16-PM-01`, `TASK-P16-PM-02`, `TASK-P17-PM-01`, `TASK-P17-PM-02`, `TASK-P18-PM-01`, `TASK-P18-PM-02`, `TASK-P19-PM-01`, `TASK-P20-PM-01`
- **참조 도메인 명세**: [SRS.md](SRS.md)
- **기본 URL**: `/api/v1` (시스템 헬스체크 `/api/health`, 내부 스케줄러 트리거 `/api/internal/scheduler`)

> **[구현 상태 안내]**: 본 문서에 정의된 Phase 01~19 전체 **70개 엔드포인트** 및 **35개 표준 `ErrorCode`**(F1~F12 마스터 확장 로드맵, Phase 13~18 외용제·낱알 로컬 카탈로그·Cloud Run 배포·`약이음` 리브랜딩·서버리스 알림·운영 Mail Sender·Cloudflare R2 프로필 이미지·Flyway `V6` 및 Phase 19 Cloud Run `/secrets/.env[.properties]` SMTP 바인딩 핫픽스 포함)는 백엔드 구현·독립 QA·PM 최종 검수(`97개 클래스 / 427개 테스트 통과`, Checkstyle 0건, JaCoCo Line `91.38%`, `bootJar` `94.7 MB`)가 완료된 상태다. **Phase 20 신규 2개 엔드포인트(`POST /api/v1/auth/signup/email-verification/{request,confirm}`), `POST /api/v1/auth/signup` `emailVerificationToken` 확장 및 신규 `ErrorCode` 4종**(합계 **72개 엔드포인트 · 39개 `ErrorCode`**)은 `TASK-P20-PM-01`에서 사전 계약을 확정했으며 `TASK-P20-DEV-01`·`QA-01`에서 구현·검증할 예정이다.

---

## 1. 공통 API 규격 (Common Conventions)

### 1.1 요청 및 헤더 규격
- **Content-Type**: `application/json; charset=UTF-8`
- **인증 헤더 (Authentication)**:
  - 인증이 필요한 모든 엔드포인트는 HTTP 요청 헤더에 Access Token을 포함한다:
    ```http
    Authorization: Bearer <accessToken>
    ```
  - Refresh Token은 로그인/재발급 시 `HttpOnly; Path=/api/v1/auth; SameSite=Lax` 속성(운영 환경에서는 `Secure` 추가)을 가진 `refresh_token` 쿠키로 전달한다.
- **날짜 및 시간 포맷 (ISO-8601)**:
  - 날짜(`LocalDate`): `"2026-11-09"` (`YYYY-MM-DD`)
  - 시각(`LocalTime`): `"08:00:00"` 또는 요청 시 `"08:00"` 허용 (`HH:mm:ss` / `HH:mm`)
  - 일시(`OffsetDateTime`): `"2026-11-09T08:00:00+09:00"`

### 1.2 공통 응답 래퍼 (`ApiResponse<T>`)

모든 API 응답은 성공/실패 여부와 관계없이 아래의 단일 JSON 구조를 반환한다.

#### 성공 응답 예시 (`200 OK` / `201 Created`)
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "요청을 성공적으로 처리했습니다.",
  "data": {
    "id": 1
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```
- 반환할 데이터가 없는 경우(예: 로그아웃, 삭제) `"data": null`을 반환한다.

#### 페이지네이션 응답 래퍼 (`PageResponse<T>`)
목록 페이징 조회 시 `data` 내부에 다음 구조를 사용한다:
```json
{
  "content": [ ... ],
  "page": 0,
  "size": 20,
  "totalElements": 125,
  "totalPages": 7,
  "hasNext": true
}
```

#### 실패 응답 예시 (`4xx` / `5xx`)
```json
{
  "success": false,
  "code": "COMMON_INVALID_INPUT",
  "message": "입력값이 올바르지 않습니다.",
  "errors": [
    {
      "field": "dosageAmount",
      "value": "-1",
      "reason": "1회 복용량은 0보다 커야 합니다."
    }
  ],
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```

### 1.3 표준 에러 코드 카탈로그 (`ErrorCode`)

| 도메인 | 에러 코드 (`code`) | HTTP 상태 | 기본 메시지 | 발생 조건 |
|---|---|---|---|---|
| **공통** | `COMMON_INVALID_INPUT` | `400 Bad Request` | 입력값이 올바르지 않습니다. | `@Valid` 검증 실패, 파라미터 누락/형식 오류 |
| **공통** | `COMMON_METHOD_NOT_ALLOWED` | `405 Method Not Allowed` | 지원하지 않는 HTTP 메서드입니다. | 잘못된 HTTP Method 호출 |
| **공통** | `COMMON_INTERNAL_ERROR` | `500 Internal Server Error` | 서버 내부 오류가 발생했습니다. | 예기치 않은 런타임 예외 |
| **인증/회원** | `AUTH_UNAUTHORIZED` | `401 Unauthorized` | 인증이 필요하거나 토큰이 만료되었습니다. | Access Token 누락, 만료, 서명 불일치 |
| **인증/회원** | `AUTH_INVALID_CREDENTIALS` | `401 Unauthorized` | 이메일 또는 비밀번호가 일치하지 않습니다. | 로그인 실패 |
| **인증/회원** | `AUTH_REFRESH_TOKEN_EXPIRED` | `401 Unauthorized` | 리프레시 토큰이 만료되었거나 유효하지 않습니다. | 쿠키 누락, Redis 미존재 또는 만료 |
| **인증/회원** | `AUTH_OAUTH2_EXCHANGE_FAILED` | `400 Bad Request` | 소셜 로그인 인증 정보 교환에 실패했습니다. | 유효하지 않은 OAuth2 인가 코드 |
| **인증/회원** | `USER_EMAIL_DUPLICATED` | `409 Conflict` | 이미 가입된 이메일입니다. | 회원가입 시 이메일 중복 |
| **인증/회원** | `USER_NOT_FOUND` | `404 Not Found` | 사용자를 찾을 수 없습니다. | 대상 회원 미존재 |
| **인증/회원** | `USER_PASSWORD_MISMATCH` | `400 Bad Request` | 현재 비밀번호가 일치하지 않습니다. | (Phase 08 신규) 비밀번호 변경 또는 `LOCAL` 회원 탈퇴 시 현재 비밀번호 불일치 |
| **인증/회원** | `USER_PASSWORD_CHANGE_NOT_ALLOWED` | `400 Bad Request` | 소셜 로그인 계정은 비밀번호를 변경할 수 없습니다. | (Phase 08 신규) `authProvider != LOCAL` 계정의 비밀번호 변경 시도 |
| **프로필/공유** | `PROFILE_NOT_FOUND` | `404 Not Found` | 프로필을 찾을 수 없습니다. | 대상 `profileId` 미존재 |
| **프로필/공유** | `PROFILE_ACCESS_DENIED` | `403 Forbidden` | 해당 프로필에 대한 접근 권한이 없습니다. | 무권한 사용자 접근 또는 `VIEWER`의 쓰기 요청 |
| **프로필/공유** | `PROFILE_OWNER_ONLY` | `403 Forbidden` | 프로필 소유자만 수행할 수 있는 작업입니다. | 비소유자의 프로필 삭제/초대코드 발급 시도 |
| **프로필/공유** | `PROFILE_SELF_DELETE_FORBIDDEN` | `400 Bad Request` | 기본 본인(SELF) 프로필은 삭제할 수 없습니다. | `relationship == SELF` 기본 프로필 삭제 시도 |
| **프로필/공유** | `SHARE_INVITE_INVALID` | `400 Bad Request` | 유효하지 않거나 만료된 초대 코드입니다. | 초대 코드 미존재, 만료(`inviteExpiresAt`), 취소됨 |
| **프로필/공유** | `SHARE_ALREADY_MEMBER` | `409 Conflict` | 이미 해당 프로필을 공유받고 있거나 소유자입니다. | 소유자 본인 수락 또는 중복 수락 시도 |
| **공공데이터** | `DRUG_NOT_FOUND` | `404 Not Found` | 의약품 정보를 찾을 수 없습니다. | 해당 `itemSeq` 미존재 |
| **공공데이터** | `DRUG_EXTERNAL_API_ERROR` | `502 Bad Gateway` | 외부 의약품 공공데이터 서버 연동에 실패했습니다. | 식약처 OpenAPI 타임아웃 또는 장애 |
| **복용약물** | `MEDICATION_NOT_FOUND` | `404 Not Found` | 복용 약물 정보를 찾을 수 없습니다. | 해당 프로필 내 `medicationId` 미존재 |
| **스케줄** | `SCHEDULE_NOT_FOUND` | `404 Not Found` | 복약 스케줄을 찾을 수 없습니다. | 해당 프로필 내 `scheduleId` 미존재 |
| **스케줄** | `SCHEDULE_INVALID_CONFIG` | `400 Bad Request` | 스케줄 설정값이 유형과 맞지 않습니다. | `TIME_SLOT`에 `timeSlot` 누락, `INTERVAL_HOURS`에 `intervalHours` 누락 등 |
| **복약기록** | `INTAKE_LOG_NOT_FOUND` | `404 Not Found` | 복약 기록을 찾을 수 없습니다. | 해당 프로필 내 `logId` 미존재 |
| **복약기록** | `INTAKE_SNOOZE_LIMIT_EXCEEDED` | `400 Bad Request` | 다시 알림(Snooze) 최대 횟수(3회)를 초과했습니다. | `snoozeCount >= 3` 상태에서 추가 Snooze 요청 |
| **복약기록** | `INTAKE_INVALID_STATUS_TRANSITION` | `400 Bad Request` | 현재 상태에서 요청한 상태로 변경할 수 없습니다. | 이미 `TAKEN`인 로그에 Snooze 요청 등 |
| **알림** | `NOTIFICATION_NOT_FOUND` | `404 Not Found` | 알림 이력을 찾을 수 없습니다. | (Phase 09 신규) 미존재 또는 타인 소유의 `notificationId` 읽음 처리 시도 |
| **복용약물** | `MEDICATION_NOT_PRN` | `400 Bad Request` | 필요시 복용(PRN) 약물이 아닙니다. | (Phase 10 신규) `prn = false` 정기 약물에 PRN 복용 기록 시도 |
| **복약기록** | `PRN_SAFETY_GUARD_TRIGGERED` | `409 Conflict` | PRN 최소 복용 간격 또는 1일 최대 횟수를 초과했습니다. | (Phase 10 신규) 최소 간격 미경과 또는 1일 최대 횟수 초과 상태에서 `force = false` 요청 |
| **복약기록** | `PRN_INTAKE_LOG_NOT_FOUND` | `404 Not Found` | 필요시 복용 기록을 찾을 수 없습니다. | (Phase 10 신규) 해당 프로필 내 `prnLogId` 미존재 |
| **이상반응** | `SYMPTOM_LOG_NOT_FOUND` | `404 Not Found` | 증상·이상반응 기록을 찾을 수 없습니다. | (Phase 10 신규) 해당 프로필 내 `symptomLogId` 미존재 |
| **인증/회원** | `AUTH_PASSWORD_RESET_TOKEN_INVALID` | `400 Bad Request` | 비밀번호 재설정 토큰이 유효하지 않거나 만료되었습니다. | (Phase 12 신규) 미존재·만료·이미 사용된 비밀번호 재설정 토큰으로 변경 시도 |
| **OCR** | `OCR_INVALID_IMAGE` | `400 Bad Request` | 지원하지 않는 이미지 형식이거나 파일 크기가 제한(10MB)을 초과했습니다. | (Phase 12 신규) 빈 파일, 비허용 MIME(`jpeg`/`png`/`webp` 외), 10MB 초과 업로드 |
| **OCR** | `OCR_EXTERNAL_API_ERROR` | `502 Bad Gateway` | 외부 처방전 OCR 분석 서버 연동에 실패했습니다. | (Phase 12 신규) 외부 Vision/OCR API 타임아웃 또는 장애 |
| **프로필/스토리지** | `PROFILE_IMAGE_INVALID` | `400 Bad Request` | 지원하지 않는 프로필 이미지 형식이거나 파일 크기가 제한(5MB)을 초과했습니다. | (Phase 18 신규) 빈 파일, 매직 바이트 불일치(`jpeg`/`png`/`webp` 외), 5MB 초과 업로드 |
| **프로필/스토리지** | `STORAGE_UPLOAD_FAILED` | `502 Bad Gateway` | 프로필 이미지 저장소(Cloudflare R2) 연동에 실패했습니다. | (Phase 18 신규) R2 `PutObject` 네트워크 타임아웃·인증·서버 장애 |
| **인증/회원** | `AUTH_EMAIL_VERIFICATION_INVALID` | `400 Bad Request` | 이메일 인증코드 또는 인증 토큰이 유효하지 않거나 만료되었습니다. | (Phase 20 예정) 인증코드 불일치·만료, `emailVerificationToken` 누락·만료·재사용·이메일 불일치 |
| **인증/회원** | `AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED` | `400 Bad Request` | 이메일 인증코드 입력 허용 횟수(5회)를 초과했습니다. 인증코드를 다시 요청해 주세요. | (Phase 20 예정) 동일 인증코드 5회 오입력으로 코드 즉시 폐기됨 |
| **인증/회원** | `AUTH_EMAIL_VERIFICATION_COOLDOWN` | `429 Too Many Requests` | 인증코드 재발송 대기 시간 중이거나 일일 발송 한도를 초과했습니다. 잠시 후 다시 시도해 주세요. | (Phase 20 예정) 동일 이메일 60초 재발송 쿨다운 미경과 또는 일일 10회 발송 상한 초과 |
| **인증/회원** | `AUTH_EMAIL_SEND_FAILED` | `502 Bad Gateway` | 인증 메일 발송에 실패했습니다. 잠시 후 다시 시도해 주세요. | (Phase 20 예정) 회원가입 인증 메일 SMTP 전송 장애(Redis 코드·쿨다운 키 즉시 롤백 정리) |

> **보안 필터 응답 안내 (Phase 09 `DEV-05` 반영)**:
> - **Access Token 즉시 무효화**: 로그아웃, 비밀번호 변경, 회원탈퇴 직후 기존에 발급된 Access Token으로 보호 API를 호출하면 만료 전이라도 즉시 `401 AUTH_UNAUTHORIZED`가 반환된다.
> - **핵심 API Rate Limiting**: `POST /api/v1/auth/login`(IP별), `POST /api/v1/auth/signup`(IP별), `POST /api/v1/auth/password-reset/request`(IP별), `GET /api/v1/drugs/search`(인증 계정별), **(Phase 17 신규) `POST /api/v1/notifications/test`(인증 계정별 분당 5회)**, **(Phase 18 신규) `POST /api/v1/profiles/{profileId}/image`(인증 계정별 분당 10회)**, **(Phase 20 예정) `POST /api/v1/auth/signup/email-verification/request`(IP별 분당 5회)·`POST /api/v1/auth/signup/email-verification/confirm`(IP별 분당 10회)** 요청이 허용 한도를 초과하면 필터 계층에서 HTTP `429 Too Many Requests`와 `Retry-After`·`X-RateLimit-*` 헤더 및 표준 `ApiResponse` JSON(`code: "COMMON_TOO_MANY_REQUESTS"`)을 반환한다.
> - **CORS**: `CORS_ALLOWED_ORIGINS` 환경변수 기반으로 허용 오리진·`Access-Control-Allow-Credentials: true` 및 `OPTIONS` 프리플라이트를 지원한다.

---

## 2. 엔드포인트 요약표 (Endpoint Summary Table)

| 분류 | Method | URI | 권한 | 설명 |
|---|---|---|---|---|
| **System** | `GET` | `/api/health` | Public | 서버 상태 및 헬스체크 |
| **Auth** | `POST` | `/api/v1/auth/signup/email-verification/request` | Public | (Phase 20 예정) 회원가입 6자리 이메일 인증코드 발송 (미가입 검증·60초 쿨다운·일 10회·IP Rate Limit) |
| **Auth** | `POST` | `/api/v1/auth/signup/email-verification/confirm` | Public | (Phase 20 예정) 회원가입 6자리 이메일 인증코드 확인 및 1회용 `verificationToken` 발급 (최대 5회 시도) |
| **Auth** | `POST` | `/api/v1/auth/signup` | Public | 이메일 회원가입 및 기본 `SELF` 프로필 생성 (`prod` 시 `emailVerificationToken` 필수 검증) |
| **Auth** | `POST` | `/api/v1/auth/login` | Public | 이메일 로그인 (Access Token + Refresh 쿠키 발급) |
| **Auth** | `POST` | `/api/v1/auth/oauth2/{provider}` | Public | 카카오/구글 OAuth2 인가 코드 교환 로그인 |
| **Auth** | `POST` | `/api/v1/auth/refresh` | Public(Cookie) | Refresh Token 쿠키 기반 토큰 재발급 |
| **Auth** | `POST` | `/api/v1/auth/logout` | Authenticated | 로그아웃 및 Refresh Token 폐기 |
| **Auth** | `POST` | `/api/v1/auth/password-reset/request` | Public | (Phase 12 신규) 이메일 비밀번호 재설정 요청 (계정 열거 방지·IP Rate Limit) |
| **Auth** | `POST` | `/api/v1/auth/password-reset/confirm` | Public | (Phase 12 신규) 1회용 토큰 검증 및 새 비밀번호 확정 (기존 세션 즉시 무효화) |
| **User** | `GET` | `/api/v1/users/me` | Authenticated | 내 계정 정보 조회 |
| **User** | `PATCH` | `/api/v1/users/me` | Authenticated | 내 계정 정보 및 전체 알림 설정 수정 |
| **User** | `PATCH` | `/api/v1/users/me/password` | Authenticated | (Phase 08 신규) `LOCAL` 계정 비밀번호 변경 |
| **User** | `DELETE` | `/api/v1/users/me` | Authenticated | (Phase 08 신규) 회원탈퇴 (Hard Delete + FK 정리 및 세션 파기) |
| **Profile** | `POST` | `/api/v1/profiles` | Authenticated | 복용 대상자(부모님, 자녀 등) 프로필 추가 생성 |
| **Profile** | `GET` | `/api/v1/profiles` | Authenticated | 내 소유 프로필 및 공유받은 프로필 목록 조회 |
| **Profile** | `GET` | `/api/v1/profiles/{profileId}` | `VIEWER` 이상 | 프로필 상세 정보 및 슬롯 시각 조회 |
| **Profile** | `PATCH` | `/api/v1/profiles/{profileId}` | `EDITOR` 이상 | 프로필 기본 정보, 슬롯 시각, 미복용 기준 시간 수정 |
| **Profile** | `DELETE` | `/api/v1/profiles/{profileId}` | `OWNER` 전용 | 프로필 삭제 (기본 `SELF` 프로필 제외, R2 아바타 연쇄 삭제) |
| **Profile** | `POST` | `/api/v1/profiles/{profileId}/image` | `EDITOR` 이상 | (Phase 18 신규) 프로필 아바타 이미지 업로드·교체 (Cloudflare R2, 최대 5MB) |
| **Profile** | `DELETE` | `/api/v1/profiles/{profileId}/image` | `EDITOR` 이상 | (Phase 18 신규) 프로필 아바타 이미지 삭제 (기본 아바타로 복원, 멱등) |
| **Share** | `POST` | `/api/v1/profiles/{profileId}/shares/invite` | `OWNER` 전용 | 보호자 공유 초대 코드 발급 |
| **Share** | `POST` | `/api/v1/profiles/shares/accept` | Authenticated | 초대 코드로 프로필 공유 수락 |
| **Share** | `GET` | `/api/v1/profiles/{profileId}/shares` | `VIEWER` 이상 | 프로필 공유 보호자 목록 조회 |
| **Share** | `PATCH` | `/api/v1/profiles/{profileId}/shares/{shareId}` | `OWNER` / 본인 | 공유 권한(`CAREGIVER_EDITOR`/`VIEWER`) 및 알림 설정 변경 |
| **Share** | `DELETE` | `/api/v1/profiles/{profileId}/shares/{shareId}` | `OWNER` / 본인 | 공유 권한 회수(소유자) 또는 공유 나가기(공유자) |
| **Drug** | `GET` | `/api/v1/drugs/search` | Authenticated | 식약처 허가정보(전문의약품·일반의약품) + e약은요 통합 검색 및 캐싱 |
| **Drug** | `GET` | `/api/v1/drugs/{itemSeq}` | Authenticated | 의약품 상세 조회 (DUR·임부금기·병용금기·상담 문구 포함 `warnings`) |
| **Drug** | `GET` | `/api/v1/drugs/identify` | Authenticated | (Phase 12 신규) 식약처 낱알 식별(모양·색상·각인) 검색 및 Redis 캐싱 |
| **Medication** | `POST` | `/api/v1/profiles/{profileId}/medications` | `EDITOR` 이상 | 프로필별 복용 약물 등록 (공공데이터 연동 또는 수기) |
| **Medication** | `POST` | `/api/v1/profiles/{profileId}/medications/ocr-draft` | `EDITOR` 이상 | (Phase 12 신규) 처방전·약봉투 이미지 OCR 초안 생성 + 식약처 매칭·DUR 사전 점검 |
| **Medication** | `POST` | `/api/v1/profiles/{profileId}/medications/dur-check` | `VIEWER` 이상 | (Phase 05 신규) 다건 약물 등록 전 DUR·병용금기·효능군중복 일괄 사전 체크 |
| **Medication** | `GET` | `/api/v1/profiles/{profileId}/medications` | `VIEWER` 이상 | 프로필별 복용 약물 목록 조회 (`activeOnly`, `groupName` 필터 및 `warnings` 포함) |
| **Medication** | `GET` | `/api/v1/profiles/{profileId}/medications/groups` | `VIEWER` 이상 | (Phase 06 신규) 프로필별 사용 중인 고유 약물 그룹명 목록 조회 |
| **Medication** | `GET` | `/api/v1/profiles/{profileId}/medications/{medicationId}` | `VIEWER` 이상 | 복용 약물 상세 및 주의사항 조회 |
| **Medication** | `PATCH` | `/api/v1/profiles/{profileId}/medications/{medicationId}` | `EDITOR` 이상 | 복용 약물 정보, `groupName`, 잔여 수량, 활성 여부 수정 |
| **Medication** | `DELETE` | `/api/v1/profiles/{profileId}/medications/{medicationId}` | `EDITOR` 이상 | 복용 약물 비활성화/삭제 |
| **Medication** | `POST` | `/api/v1/profiles/{profileId}/medications/{medicationId}/refill` | `EDITOR` 이상 | (Phase 10 신규) 약물 재처방·리필 수량 추가 및 리필 이력 기록 |
| **Medication** | `GET` | `/api/v1/profiles/{profileId}/medications/{medicationId}/refills` | `VIEWER` 이상 | (Phase 10 신규) 약물 리필 이력 목록 조회 |
| **Schedule** | `POST` | `/api/v1/profiles/{profileId}/schedules` | `EDITOR` 이상 | 하이브리드 복약 스케줄 등록 |
| **Schedule** | `POST` | `/api/v1/profiles/{profileId}/schedules/batch` | `EDITOR` 이상 | (Phase 06 신규) 복수 시간대·다건 복약 스케줄 원자적 일괄 등록 (1~30건) |
| **Schedule** | `GET` | `/api/v1/profiles/{profileId}/schedules` | `VIEWER` 이상 | 프로필별 복약 스케줄 목록 조회 (`medicationGroupName` 포함) |
| **Schedule** | `PATCH` | `/api/v1/profiles/{profileId}/schedules/{scheduleId}` | `EDITOR` 이상 | 복약 스케줄 수정 |
| **Schedule** | `DELETE` | `/api/v1/profiles/{profileId}/schedules/{scheduleId}` | `EDITOR` 이상 | 복약 스케줄 비활성화/삭제 |
| **IntakeLog** | `GET` | `/api/v1/profiles/{profileId}/intake-logs` | `VIEWER` 이상 | 일자별 복약 체크리스트 조회 (On-Demand 보정 생성, `medicationGroupName` 포함) |
| **IntakeLog** | `PATCH` | `/api/v1/profiles/{profileId}/intake-logs/{logId}/status` | `EDITOR` 이상 | 복약 상태 변경(`TAKEN`/`SKIPPED`/`PENDING`) 및 수량 차감·복원 |
| **IntakeLog** | `PATCH` | `/api/v1/profiles/{profileId}/intake-logs/batch-status` | `EDITOR` 이상 | (Phase 08 신규) 다건 복약 상태 일괄 변경 (1~30건, 멱등 건너뜀 지원) |
| **IntakeLog** | `POST` | `/api/v1/profiles/{profileId}/intake-logs/{logId}/snooze` | `EDITOR` 이상 | 다시 알림(Snooze: 10분/30분, 최대 3회) 설정 |
| **IntakeLog** | `POST` | `/api/v1/profiles/{profileId}/intake-logs/prn` | `EDITOR` 이상 | (Phase 10 신규) 필요시 복용(PRN) 기록 및 최소 간격·1일 최대 횟수 안전 가드 |
| **IntakeLog** | `GET` | `/api/v1/profiles/{profileId}/intake-logs/prn` | `VIEWER` 이상 | (Phase 10 신규) 필요시 복용(PRN) 이력 조회 (`startDate`~`endDate`) |
| **IntakeLog** | `DELETE` | `/api/v1/profiles/{profileId}/intake-logs/prn/{prnLogId}` | `EDITOR` 이상 | (Phase 10 신규) 필요시 복용(PRN) 기록 삭제 및 잔여 수량 복원 |
| **IntakeLog** | `GET` | `/api/v1/profiles/{profileId}/intake-logs/export` | `VIEWER` 이상 | (Phase 11 신규) 복약 이력 CSV/JSON 백업 다운로드 (`includePrn`, UTF-8 BOM 지원) |
| **Statistics** | `GET` | `/api/v1/profiles/{profileId}/intake-logs/calendar` | `VIEWER` 이상 | 월간 복약 캘린더 일자별 달성 현황 요약 조회 |
| **Statistics** | `GET` | `/api/v1/profiles/{profileId}/statistics/adherence` | `VIEWER` 이상 | 기간별 전체 및 약물별 복약 순응도 통계 리포트 (`groupName` 포함) |
| **Statistics** | `GET` | `/api/v1/profiles/{profileId}/statistics/insights` | `VIEWER` 이상 | (Phase 11 신규) 복약 스트릭(연속 달성일) 및 시간대별 취약 패턴 인사이트 조회 |
| **Report** | `GET` | `/api/v1/profiles/{profileId}/reports/medical-summary` | `VIEWER` 이상 | (Phase 11 신규) 병원·약국 제출용 통합 복약 요약 리포트 조회 |
| **Notification** | `POST` | `/api/v1/notifications/subscriptions` | Authenticated | PWA Web Push 구독 정보 등록 |
| **Notification** | `DELETE` | `/api/v1/notifications/subscriptions` | Authenticated | PWA Web Push 구독 해제 |
| **Notification** | `GET` | `/api/v1/notifications/preferences` | Authenticated | (Phase 09 신규) 알림 세부 수신 설정 및 방해 금지 시간 조회 |
| **Notification** | `PATCH` | `/api/v1/notifications/preferences` | Authenticated | (Phase 09 신규) 알림 세부 수신 설정 및 방해 금지 시간 수정 |
| **Notification** | `GET` | `/api/v1/notifications` | Authenticated | (Phase 09 신규) 인앱 알림 이력함 조회 (`unreadCount` 포함) |
| **Notification** | `PATCH` | `/api/v1/notifications/{notificationId}/read` | Authenticated | (Phase 09 신규) 인앱 알림 단건 읽음 처리 |
| **Notification** | `PATCH` | `/api/v1/notifications/read-all` | Authenticated | (Phase 09 신규) 인앱 알림 전체 일괄 읽음 처리 |
| **Notification** | `POST` | `/api/v1/notifications/test` | Authenticated | (Phase 17 신규) 본인 활성 단말 Web Push 테스트 알림 즉시 발송 및 연동 상태 진단 |
| **Scheduler** | `POST` | `/api/internal/scheduler/tick` | `X-Scheduler-Secret` | (Phase 17 신규) Redis Smart Gate 기반 정시·다시 알림 및 미복용 전환 트리거 (1분 주기) |
| **Scheduler** | `POST` | `/api/internal/scheduler/daily-maintenance` | `X-Scheduler-Secret` | (Phase 17 신규) 당일 `IntakeLog` 선생성 및 30일 경과 알림 이력 일괄 정리 트리거 (00:01 KST) |
| **Scheduler** | `POST` | `/api/internal/scheduler/low-stock` | `X-Scheduler-Secret` | (Phase 17 신규) 약물 소진 임박 알림(`LOW_STOCK_ALERT`) 일괄 발송 트리거 (09:00 KST) |
| **Dashboard** | `GET` | `/api/v1/dashboard/today` | Authenticated | (Phase 09 신규) 소유·공유 전체 프로필 오늘 복약 대시보드 통합 조회 |
| **Symptom** | `POST` | `/api/v1/profiles/{profileId}/symptoms` | `EDITOR` 이상 | (Phase 10 신규) 복약 이상반응·증상 메모 등록 |
| **Symptom** | `GET` | `/api/v1/profiles/{profileId}/symptoms` | `VIEWER` 이상 | (Phase 10 신규) 복약 이상반응·증상 메모 목록 조회 (기간·약물 필터, 페이징) |
| **Symptom** | `PATCH` | `/api/v1/profiles/{profileId}/symptoms/{symptomLogId}` | `EDITOR` 이상 | (Phase 10 신규) 복약 이상반응·증상 메모 수정 |
| **Symptom** | `DELETE` | `/api/v1/profiles/{profileId}/symptoms/{symptomLogId}` | `EDITOR` 이상 | (Phase 10 신규) 복약 이상반응·증상 메모 삭제 |

> **권한 표기 기준**:
> - `OWNER`: `Profile.ownerUser` 본인
> - `EDITOR` 이상: `OWNER` 또는 `ProfileShare.status == ACCEPTED && shareRole == CAREGIVER_EDITOR`
> - `VIEWER` 이상: `EDITOR` 이상 또는 `ProfileShare.status == ACCEPTED && shareRole == VIEWER`

---

## 3. System / Health API

### 3.1 서버 헬스체크
- **URI**: `GET /api/health`
- **권한**: Public
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "OK",
  "data": {
    "status": "UP",
    "service": "yakieum-back"
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```

---

## 4. Auth & User API (`com.yakieum.domain.user`)

### 4.1 이메일 회원가입 (`POST /api/v1/auth/signup`)
- **설명**: 신규 회원을 생성하고, 즉시 약물 관리를 시작할 수 있도록 기본 본인(`relationship = SELF`) 프로필을 함께 생성한다.
- **Request Body**:
```json
{
  "email": "user@yakieum.com",
  "password": "Password123!",
  "name": "홍길동",
  "birthDate": "1990-05-15",
  "gender": "MALE",
  "emailVerificationToken": "a1b2c3d4e5f6..."
}
```
  - `email`: 필수, 이메일 형식
  - `password`: 필수, 8~64자 (영문, 숫자, 특수문자 조합 권장)
  - `name`: 필수, 1~100자
  - `birthDate`, `gender`: 선택 (기본 `SELF` 프로필에 반영)
  - `emailVerificationToken` *(Phase 20 예정)*: `4.1.2` 인증코드 확인으로 발급받은 1회용 토큰(TTL 15분). `prod` 프로파일(`yakieum.email-verification.required=true`)에서는 필수이며, 누락·만료·재사용·요청 `email` 불일치 시 `400 AUTH_EMAIL_VERIFICATION_INVALID` 반환(`local`/`test` 기본 `required=false`에서는 미전달 허용, 전달 시에는 유효성 검증).
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "회원가입이 완료되었습니다.",
  "data": {
    "userId": 1,
    "email": "user@yakieum.com",
    "name": "홍길동",
    "defaultProfileId": 10,
    "accessToken": "eyJhbGciOiJIUzI1NiIs...",
    "accessTokenExpiresIn": 3600
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```
  - **Response Cookie**: `Set-Cookie: refresh_token=<token>; HttpOnly; Path=/api/v1/auth; Max-Age=1209600; SameSite=Lax`

#### 4.1.1 (Phase 20 예정) 회원가입 이메일 인증코드 발송 (`POST /api/v1/auth/signup/email-verification/request`)
- **권한**: Public (IP별 Rate Limiting 분당 `5`회, 초과 시 `429 COMMON_TOO_MANY_REQUESTS`)
- **Request Body**:
```json
{
  "email": "user@yakieum.com"
}
```
  - `email`: 필수, 이메일 형식, 최대 255자
- **동작 규칙**:
  - 정규화 이메일(`trim().toLowerCase()`)이 이미 `users` 테이블에 가입되어 있으면 **`409 USER_EMAIL_DUPLICATED`**를 즉시 반환한다(불필요한 메일 쿼터 소모 방지; 프론트엔드는 "이미 가입된 이메일입니다" 안내와 함께 로그인 및 비밀번호 찾기(`/forgot-password`) 이동 링크를 노출한다).
  - 동일 이메일 60초 재발송 쿨다운 미경과 또는 일일 10회 발송 상한 초과 시 **`429 AUTH_EMAIL_VERIFICATION_COOLDOWN`** 반환.
  - 미가입·쿨다운 통과 시 6자리 숫자 인증코드를 생성해 해시로 Redis(TTL 5분, 최대 5회 시도)에 저장하고 UTF-8 HTML+Plain-Text 메일을 발송한다(SMTP 발송 실패 시 Redis 코드·쿨다운 키 즉시 롤백 삭제 및 **`502 AUTH_EMAIL_SEND_FAILED`** 반환).
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "입력하신 이메일로 6자리 인증코드를 발송했습니다.",
  "data": {
    "email": "user@yakieum.com",
    "expiresInSeconds": 300,
    "resendCooldownSeconds": 60
  },
  "timestamp": "2026-11-27T12:30:00+09:00"
}
```

#### 4.1.2 (Phase 20 예정) 회원가입 이메일 인증코드 확인 (`POST /api/v1/auth/signup/email-verification/confirm`)
- **권한**: Public (IP별 Rate Limiting 분당 `10`회, 초과 시 `429 COMMON_TOO_MANY_REQUESTS`)
- **Request Body**:
```json
{
  "email": "user@yakieum.com",
  "code": "482913"
}
```
  - `email`: 필수, 이메일 형식
  - `code`: 필수, 숫자 6자리 (`^[0-9]{6}$`)
- **동작 규칙**:
  - Redis에 코드가 없거나 만료되었거나 코드가 일치하지 않으면 `400 AUTH_EMAIL_VERIFICATION_INVALID` 반환.
  - 오입력 누적 **5회** 도달 시 코드 키를 즉시 폐기하고 **`400 AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED`** 반환(재발송 필요).
  - 일치 시 코드 키를 삭제하고 1회용 `verificationToken`(32바이트 URL-safe Base64, TTL 15분)을 발급해 반환한다. 클라이언트는 해당 토큰을 `4.1 POST /api/v1/auth/signup`의 `emailVerificationToken`으로 전달한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "이메일 인증이 완료되었습니다.",
  "data": {
    "email": "user@yakieum.com",
    "verificationToken": "a1b2c3d4e5f6...",
    "expiresInSeconds": 900
  },
  "timestamp": "2026-11-27T12:31:00+09:00"
}
```

### 4.2 이메일 로그인 (`POST /api/v1/auth/login`)
- **Request Body**:
```json
{
  "email": "user@yakieum.com",
  "password": "Password123!"
}
```
- **Response (`200 OK`)**: `4.1`과 동일한 토큰 및 기본 프로필 정보 반환 (`Set-Cookie: refresh_token=...` 포함).

### 4.3 OAuth2 소셜 로그인 (`POST /api/v1/auth/oauth2/{provider}`)
- **Path Variable**: `provider` (`kakao` | `google`, 대소문자 무관)
- **설명**: 프론트엔드가 카카오/구글 인증 후 전달한 인가 코드(`authorizationCode`)로 소셜 사용자 정보를 조회하고, 미가입 회원은 자동 가입(기본 `SELF` 프로필 생성 포함) 처리한 뒤 JWT를 발급한다.
- **Request Body**:
```json
{
  "authorizationCode": "4/0AfJohXl...",
  "redirectUri": "http://localhost:3000/auth/callback/kakao"
}
```
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "소셜 로그인이 완료되었습니다.",
  "data": {
    "userId": 2,
    "email": "kakao_user@kakao.com",
    "name": "김보호",
    "authProvider": "KAKAO",
    "isNewUser": true,
    "defaultProfileId": 11,
    "accessToken": "eyJhbGciOiJIUzI1NiIs...",
    "accessTokenExpiresIn": 3600
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```

### 4.4 토큰 재발급 (`POST /api/v1/auth/refresh`)
- **설명**: `refresh_token` HttpOnly 쿠키를 검증하여 새로운 Access Token과 회전(Rotation)된 새 `refresh_token` 쿠키를 발급한다.
- **Request**: Cookie `refresh_token` 필수 (Body 없음)
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "토큰이 재발급되었습니다.",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiIs...",
    "accessTokenExpiresIn": 3600
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```

### 4.5 로그아웃 (`POST /api/v1/auth/logout`)
- **설명**: Redis의 Refresh Token을 즉시 삭제하고 `refresh_token` 쿠키의 `Max-Age=0`을 반환한다.
- **Response (`200 OK`)**: `"data": null`

### 4.6 내 계정 정보 조회 (`GET /api/v1/users/me`) & 수정 (`PATCH /api/v1/users/me`)
- **`GET` Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "조회 성공",
  "data": {
    "userId": 1,
    "email": "user@yakieum.com",
    "name": "홍길동",
    "authProvider": "LOCAL",
    "pushEnabled": true,
    "timezone": "Asia/Seoul",
    "createdAt": "2026-11-09T08:00:00+09:00"
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```
- **`PATCH` Request Body** (부분 수정 허용):
```json
{
  "name": "홍길동(보호자)",
  "pushEnabled": true,
  "timezone": "Asia/Seoul"
}
```

### 4.7 (Phase 08 신규) 비밀번호 변경 (`PATCH /api/v1/users/me/password`)
- **권한**: Authenticated (`AuthProvider.LOCAL` 전용)
- **설명**: 현재 비밀번호를 검증한 뒤 새 비밀번호(`BCrypt`)로 변경하고, 기존 Redis Refresh Token을 폐기한다.
- **Request Body**:
```json
{
  "currentPassword": "CurrentPassword123!",
  "newPassword": "NewPassword456!"
}
```
  - `currentPassword`: 필수
  - `newPassword`: 필수 (8~100자, 공백 불가)
- **Response (`200 OK`)**: `"data": null`
- **에러 응답**: 소셜 로그인 계정이 요청 시 `400 USER_PASSWORD_CHANGE_NOT_ALLOWED`, 현재 비밀번호 불일치 시 `400 USER_PASSWORD_MISMATCH`, 입력 형식 오류 시 `400 COMMON_INVALID_INPUT`.

### 4.8 (Phase 08 신규) 회원탈퇴 (`DELETE /api/v1/users/me`)
- **권한**: Authenticated
- **설명**: 탈퇴 회원의 계정·소유 프로필·복약 데이터(`Medication`, `IntakeSchedule`, `IntakeLog`)·공유 정보(`ProfileShare`) 및 Web Push 구독을 즉시 물리 삭제(Hard Delete)하고, 타인 공유 프로필의 `IntakeLog.checkedByUser` 참조는 `NULL`로 정리한 뒤 Redis Refresh Token 폐기 및 `refresh_token` 쿠키(`Max-Age=0`)를 만료시킨다.
- **Request Body** (`LOCAL` 계정은 필수, 소셜 계정은 `{}` 또는 본문 생략 가능):
```json
{
  "currentPassword": "CurrentPassword123!"
}
```
- **Response (`200 OK`)**: `"data": null` (`Set-Cookie: refresh_token=; Max-Age=0` 포함)
- **에러 응답**: `LOCAL` 계정의 비밀번호 누락 또는 불일치 시 `400 USER_PASSWORD_MISMATCH`.

---

## 5. Profile & ProfileShare API (`com.yakieum.domain.profile`)

### 5.1 복용 대상자 프로필 생성 (`POST /api/v1/profiles`)
- **Request Body**:
```json
{
  "name": "어머니",
  "relationship": "PARENT",
  "birthDate": "1952-03-10",
  "gender": "FEMALE",
  "pregnantOrNursing": false,
  "allergyMemo": "페니실린 계열 항생제 발진 이력, 고혈압 기저질환",
  "morningSlotTime": "07:30",
  "lunchSlotTime": "12:00",
  "dinnerSlotTime": "18:00",
  "bedtimeSlotTime": "21:30",
  "missedThresholdMinutes": 120
}
```
  - `morningSlotTime` ~ `bedtimeSlotTime`, `missedThresholdMinutes` 미입력 시 [SRS.md](SRS.md) 4.2절 기본값(`08:00`, `12:30`, `18:30`, `22:30`, `120분`) 자동 적용.
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "프로필이 생성되었습니다.",
  "data": {
    "profileId": 12,
    "ownerUserId": 1,
    "name": "어머니",
    "relationship": "PARENT",
    "birthDate": "1952-03-10",
    "age": 74,
    "ageGroupWarningTarget": "SENIOR",
    "gender": "FEMALE",
    "pregnantOrNursing": false,
    "allergyMemo": "페니실린 계열 항생제 발진 이력, 고혈압 기저질환",
    "morningSlotTime": "07:30:00",
    "lunchSlotTime": "12:00:00",
    "dinnerSlotTime": "18:00:00",
    "bedtimeSlotTime": "21:30:00",
    "missedThresholdMinutes": 120,
    "profileImageUrl": null,
    "myRole": "OWNER"
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```
  - `ageGroupWarningTarget`: 생년월일 기준 `CHILD`(만 12세 미만), `SENIOR`(만 65세 이상), `ADULT`(일반), `UNKNOWN`(생년월일 미입력) 반환.
  - `profileImageUrl` *(Phase 18 신규, nullable)*: Cloudflare R2 커스텀 도메인 공개 아바타 URL(예: `https://media.ttagyulab.com/profiles/12/{uuid}.jpg`, 미등록 시 `null`). `5.2` 프로필 목록(`ProfileSummaryResponse`) 및 `11.1` 가족 대시보드(`DashboardProfileSummaryResponse`)에도 동일하게 포함된다.

### 5.2 접근 가능한 프로필 목록 조회 (`GET /api/v1/profiles`)
- **설명**: 내가 소유(`OWNER`)한 프로필과 다른 회원으로부터 공유 수락(`ACCEPTED`)한 프로필 목록을 모두 반환한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "조회 성공",
  "data": [
    {
      "profileId": 10,
      "name": "홍길동",
      "relationship": "SELF",
      "birthDate": "1990-05-15",
      "ageGroupWarningTarget": "ADULT",
      "pregnantOrNursing": false,
      "profileImageUrl": null,
      "myRole": "OWNER",
      "isShared": false,
      "activeMedicationCount": 2
    },
    {
      "profileId": 12,
      "name": "어머니",
      "relationship": "PARENT",
      "birthDate": "1952-03-10",
      "ageGroupWarningTarget": "SENIOR",
      "pregnantOrNursing": false,
      "profileImageUrl": "https://media.ttagyulab.com/profiles/12/a1b2c3d4e5f6.jpg",
      "myRole": "CAREGIVER_EDITOR",
      "isShared": true,
      "ownerName": "홍길동",
      "activeMedicationCount": 4
    }
  ],
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```

### 5.3 프로필 상세 조회 (`GET /api/v1/profiles/{profileId}`), 수정 (`PATCH /api/v1/profiles/{profileId}`), 삭제 (`DELETE /api/v1/profiles/{profileId}`)
- **`GET`**: `5.1` 응답 데이터와 동일한 상세 정보 반환 (`VIEWER` 이상 가능).
- **`PATCH`**: `name`, `relationship`, `birthDate`, `gender`, `pregnantOrNursing`, `allergyMemo`, 각 슬롯 시각, `missedThresholdMinutes` 부분 수정 (`EDITOR` 이상 가능).
  - `pregnantOrNursing`: 선택 (미전달 시 기존 값 유지, 생성 시 기본값 `false`). DUR 임부금기 경보 판정에 직접 사용된다.
- **`DELETE`**: `OWNER`만 가능하며, `relationship == SELF` 기본 본인 프로필은 삭제 불가(`PROFILE_SELF_DELETE_FORBIDDEN`).

### 5.4 보호자 공유 초대 코드 발급 (`POST /api/v1/profiles/{profileId}/shares/invite`)
- **권한**: `OWNER` 전용
- **Request Body**:
```json
{
  "shareRole": "CAREGIVER_EDITOR",
  "receiveMissedAlert": true,
  "validHours": 24
}
```
  - `validHours`: 선택 (기본 `24`시간 유효)
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "초대 코드가 발급되었습니다.",
  "data": {
    "shareId": 50,
    "profileId": 12,
    "inviteCode": "YI-9F8A-2C4B",
    "shareRole": "CAREGIVER_EDITOR",
    "receiveMissedAlert": true,
    "inviteExpiresAt": "2026-11-10T08:00:00+09:00",
    "status": "PENDING"
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```

### 5.5 초대 코드 수락 (`POST /api/v1/profiles/shares/accept`)
- **권한**: Authenticated (초대받은 보호자 회원)
- **Request Body**:
```json
{
  "inviteCode": "YI-9F8A-2C4B"
}
```
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "프로필 공유 수락이 완료되었습니다.",
  "data": {
    "shareId": 50,
    "profileId": 12,
    "profileName": "어머니",
    "ownerName": "홍길동",
    "shareRole": "CAREGIVER_EDITOR",
    "receiveMissedAlert": true,
    "status": "ACCEPTED"
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```

### 5.6 공유 보호자 목록 조회 (`GET /api/v1/profiles/{profileId}/shares`), 권한/알림 수정 (`PATCH .../{shareId}`), 공유 회수/탈퇴 (`DELETE .../{shareId}`)
- **`GET`**: 해당 프로필의 `ACCEPTED` 및 유효 `PENDING` 공유 목록 반환.
- **`PATCH /api/v1/profiles/{profileId}/shares/{shareId}`**:
  - `OWNER`는 `shareRole`(`CAREGIVER_EDITOR` | `VIEWER`) 및 `receiveMissedAlert` 수정 가능.
  - 공유받은 본인(`sharedUser`)은 자신의 `receiveMissedAlert` 수신 여부만 수정 가능.
- **`DELETE /api/v1/profiles/{profileId}/shares/{shareId}`**:
  - `OWNER`가 호출하면 권한 회수(`REVOKED`), 공유받은 본인이 호출하면 공유 나가기 처리.

### 5.7 (Phase 18 신규) 프로필 아바타 이미지 업로드·교체 (`POST /api/v1/profiles/{profileId}/image`) 및 삭제 (`DELETE /api/v1/profiles/{profileId}/image`)
- **권한**: `EDITOR` 이상 (`VIEWER` 호출 시 `403 PROFILE_ACCESS_DENIED`)
- **업로드 요청 (`POST /api/v1/profiles/{profileId}/image`)**:
  - `Content-Type`: `multipart/form-data`
  - `file` (`MultipartFile`, 필수): 허용 형식 `image/jpeg`, `image/png`, `image/webp` (**매직 바이트 검증**), 최대 `5MB` (위반 시 `400 PROFILE_IMAGE_INVALID`)
  - Rate Limiting: 인증 계정별 분당 `10`회 초과 시 `429 COMMON_TOO_MANY_REQUESTS`
  - **동작 규칙**:
    - JPEG/PNG는 서버에서 최대 `512×512`px 축소 및 재인코딩해 EXIF(GPS·기기) 메타데이터를 완전 제거한 뒤 Cloudflare R2(`profiles/{profileId}/{uuid}.{ext}`, `Cache-Control: public, max-age=31536000, immutable`)에 업로드한다(R2 장애 시 `502 STORAGE_UPLOAD_FAILED`).
    - 기존 이미지가 존재했다면 DB 갱신 커밋 완료(`AFTER_COMMIT`) 후 이전 R2 객체를 비동기/안전 삭제하며, DB 롤백 시 신규 업로드 객체를 즉시 보상 삭제한다.
  - **Response (`200 OK`)**: `5.1` `ProfileDetailResponse` (`profileImageUrl` 갱신 반영)
    ```json
    {
      "success": true,
      "code": "SUCCESS",
      "message": "프로필 이미지가 업로드되었습니다.",
      "data": {
        "profileId": 12,
        "ownerUserId": 1,
        "name": "어머니",
        "relationship": "PARENT",
        "birthDate": "1952-03-10",
        "age": 74,
        "ageGroupWarningTarget": "SENIOR",
        "gender": "FEMALE",
        "pregnantOrNursing": false,
        "allergyMemo": "페니실린 계열 항생제 발진 이력, 고혈압 기저질환",
        "morningSlotTime": "07:30:00",
        "lunchSlotTime": "12:00:00",
        "dinnerSlotTime": "18:00:00",
        "bedtimeSlotTime": "21:30:00",
        "missedThresholdMinutes": 120,
        "profileImageUrl": "https://media.ttagyulab.com/profiles/12/a1b2c3d4e5f6.jpg",
        "myRole": "OWNER"
      },
      "timestamp": "2026-11-26T21:15:00+09:00"
    }
    ```
- **삭제 요청 (`DELETE /api/v1/profiles/{profileId}/image`)**:
  - 프로필의 `profileImageKey`/`profileImageUrl`을 `null`로 초기화하고 커밋 완료(`AFTER_COMMIT`) 후 R2 객체를 삭제한다(이미 이미지가 없더라도 멱등하게 `200 OK` 반환).
  - **Response (`200 OK`)**: `5.1` `ProfileDetailResponse` (`profileImageUrl: null`)

---

## 6. Public Drug Search API (`com.yakieum.domain.drug`)

### 6.1 식약처 허가정보 + e약은요 통합 의약품 검색 (`GET /api/v1/drugs/search`)
- **Query Parameters**:
  - `keyword` (필수, 공백 제외 2자 이상): 제품명 검색어 (예: `타이레놀`, `리피토`; 2자 미만 시 `400 COMMON_INVALID_INPUT`)
  - `etcOtc` (선택, 기본 `ALL`): 의약품 구분 필터 (`ALL` | `ETC`(전문의약품) | `OTC`(일반의약품), 대소문자 무관 정규화; 허용 외 값 입력 시 `400 COMMON_INVALID_INPUT`)
  - `includeCanceled` (선택, 기본 `false`): 허가 취소/취하 품목 포함 여부
  - `page` (선택, 기본 `0`, 음수 입력 시 `0` 보정), `size` (선택, 기본 `10`, 허용 범위 `1`~`50` — 범위 외 입력 시 기본 `10` 적용)
- **동작**:
  - 전문의약품(Rx)과 일반의약품(OTC)을 모두 포함하는 식약처 **의약품 제품 허가 목록(`getDrugPrdtPrmsnInq08`)**을 기본 소스로 조회하고, Redis 검색 결과 캐시(TTL 6시간, fail-open)를 통해 동일 쿼리 중복 호출을 절감한다.
  - **(Phase 07 Tier 1 경량 요약 선캐싱)**: 허가 목록 API에서 수신한 품목 기본 식별 메타데이터(`itemSeq`, `itemName`, `entpName`, `spcltyPblc`→`etcOtcName`, `itemIngrName`→`mainIngredient`, `cancelName`, `bigPrdtImgUrl`→`itemImageUrl`)를 로컬 `drug_caches`에 경량 요약 상태(`permitSyncedAt = null` 및 장문 상세 미채움)로 즉시 Upsert 선반영한다. 이를 통해 후속 `dur-check`·약물 등록 시 품목 기본정보 재조회를 생략하고, 상세 조회 시 추가 이미지 목록 API 재호출을 제거한다.
  - 조회된 `itemSeq`에 대해 로컬 `drug_caches`에 기존 `e약은요` 요약이 있는 경우 소비자 친화 요약(`efcyQesitm`)과 낱알 이미지를 결합해 반환하며, 로컬 `EASY_DRUG` 캐시와 매칭되면 검색 응답 `dataSource`를 `HYBRID`로 반환한다.
  - 외부 허가정보 API 장애(`DRUG_EXTERNAL_API_ERROR`) 시 로컬 `drug_caches`에서 동일 키워드·필터 조건과 일치하는 캐시가 존재하면 `200 OK` 부분 폴백을 반환하고, 매칭 캐시가 없을 때만 `502 DRUG_EXTERNAL_API_ERROR`를 반환한다.
  - `etcOtc != ALL` 또는 `includeCanceled = false` 후처리 필터링 시 제외된 건수만큼 해당 페이지의 `totalElements`를 보정(`externalTotalCount - droppedCount`, 또는 `page=0`이고 외부 조회 건수 `< size`인 경우 `filteredCount`)하므로 페이지 이동 시 총건수 표시가 미세 조정될 수 있다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "조회 성공",
  "data": {
    "content": [
      {
        "drugCacheId": 101,
        "itemSeq": "202106092",
        "itemName": "타이레놀정500밀리그람(아세트아미노펜)",
        "entpName": "(주)한국얀센",
        "etcOtcName": "일반의약품",
        "mainIngredient": "아세트아미노펜",
        "chart": "흰색의 장방형 정제",
        "efcyQesitm": "감기로 인한 발열 및 통증, 두통, 신경통, 근육통...",
        "itemImageUrl": "https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/...",
        "dataSource": "HYBRID"
      },
      {
        "drugCacheId": null,
        "itemSeq": "200001234",
        "itemName": "리피토정10밀리그램(아토르바스타틴칼슘삼수화물)",
        "entpName": "한국화이자제약(주)",
        "etcOtcName": "전문의약품",
        "mainIngredient": "아토르바스타틴칼슘삼수화물",
        "chart": null,
        "efcyQesitm": null,
        "itemImageUrl": "https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/...",
        "dataSource": "PERMIT_INFO"
      }
    ],
    "page": 0,
    "size": 10,
    "totalElements": 2,
    "totalPages": 1,
    "hasNext": false
  },
  "timestamp": "2026-11-13T21:30:00+09:00"
}
```
  - 검색 확장 필드: `drugCacheId`(로컬 `drug_caches` 미동기화 신규 품목은 `null`, 상세 조회 또는 복용약물 등록 후 채워짐), `etcOtcName`, `mainIngredient`, `chart`(로컬 캐시 보유 시 제공, 미캐싱 상태에서는 `null`), `dataSource`(`EASY_DRUG` | `PERMIT_INFO` | `HYBRID`). 전문의약품 목록 검색 단계에서는 `efcyQesitm`이 `null`일 수 있으며 상세 조회(`6.2`)에서 허가 상세 XML(`EE_DOC_DATA`)로 제공된다.

### 6.2 의약품 상세 및 프로필 맞춤형 DUR·주의사항 조회 (`GET /api/v1/drugs/{itemSeq}`)
- **Path Variable**: `itemSeq` (식약처 품목기준코드)
- **Query Parameter**: `profileId` (선택 - 전달 시 해당 프로필의 연령대, `pregnantOrNursing`, `allergyMemo` 및 **현재 복용 중인 활성 약물 목록**과 대조하여 `warnings` 배열 생성)
- **동작**:
  - **(Phase 07 Tier 3 상세 본문 지연 로드 & DUR 8종 완전 병렬화)**: 로컬 `drug_caches`가 미존재하거나 Tier 1/2 경량 요약 상태(`permitSyncedAt == null && rawPayload == null && efcyQesitm == null` 등 상세 본문 미채움)인 경우에만 `허가 상세(getDrugPrdtPrmsnDtlInq08)`와 `e약은요(getDrbEasyDrugList)`를 Virtual Threads로 병렬 호출해 장문 효능·용법·주의사항·부작용·복약지도문을 채운다(`DrugDurCache`도 미존재 시 DUR 8종을 8개 Virtual Threads로 동시 병렬 호출하며, 병용금기는 `numOfRows=100`, 나머지 단일 품목 규칙 7종은 `numOfRows=10`으로 경량 조회한다).
  - **(Phase 07 만료 캐시 Stale-While-Revalidate)**: 로컬 `drug_caches`(상세 완결 상태) 및 `drug_dur_caches`가 이미 존재하나 TTL(기본 168시간)이 만료된 경우, 사용자 요청을 블로킹하지 않고 **기존 로컬 캐시를 즉시 반환**한 뒤 백그라운드 Virtual Thread에서 비동기 재동기화를 수행한다.
  - DUR 동기화는 best-effort(8종 부분 폴백 포함)로 동작해 일시 장애·미등록 시에도 의약품 상세 응답은 정상 반환(`durSummary: null`)되며, `허가 상세`와 `e약은요` 중 한쪽만 성공하거나 기존 로컬 캐시가 존재하면 부분 폴백으로 `200 OK`를 반환한다. 양쪽 모두 미존재 시 `404 DRUG_NOT_FOUND`, 비표준 게이트웨이 JSON 응답을 포함한 외부 API 장애 + 로컬 캐시 부재 시 `502 DRUG_EXTERNAL_API_ERROR`를 반환한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "조회 성공",
  "data": {
    "drugCacheId": 102,
    "itemSeq": "200001234",
    "itemName": "리피토정10밀리그램(아토르바스타틴칼슘삼수화물)",
    "entpName": "한국화이자제약(주)",
    "etcOtcName": "전문의약품",
    "mainIngredient": "아토르바스타틴칼슘삼수화물",
    "chart": "흰색의 타원형 필름코팅정제",
    "cancelName": "정상",
    "dataSource": "PERMIT_INFO",
    "efcyQesitm": "심장혈관 질환에 대한 위험성 감소...",
    "useMethodQesitm": "초회 권장 용량은 1일 1회 10 mg이며...",
    "atpnWarnQesitm": "임부 및 수유부에게는 투여하지 않는다...",
    "atpnQesitm": "고령자 및 간기능 이상 환자 투여 시 주의...",
    "intrcQesitm": "강력한 CYP3A4 억제제(이트라코나졸 등)와 병용 금기...",
    "seQesitm": "근육병증, 횡문근융해증, 간효소 수치 상승...",
    "depositMethodQesitm": "기밀용기, 실온(1~30℃) 보관",
    "pnDocText": "의사의 지시에 따라 일정한 시간에 복용하세요.",
    "itemImageUrl": "https://nedrug.mfds.go.kr/...",
    "durSummary": {
      "hasAgeTaboo": false,
      "hasElderlyCaution": true,
      "hasPregnancyTaboo": true,
      "hasDosageCaution": false,
      "hasDurationCaution": false,
      "hasSplitCaution": false,
      "efficacyGroupName": "고지혈증치료제",
      "elderlyCautionContent": "고령자에서는 근육병증 위험 증가 주의",
      "pregnancyTabooContent": "1등급: 태아 기형 및 독성 유발 가능성으로 투여 금기"
    },
    "consultationNotice": "본 의약품 및 DUR 안전 정보는 참고용입니다. 실제 복용 및 변경·중단 여부는 반드시 담당 의사 또는 약사와 상담하세요.",
    "warnings": [
      {
        "type": "AGE_CAUTION",
        "severity": "WARNING",
        "source": "DUR",
        "target": "SENIOR",
        "message": "고령자(만 65세 이상) 노인주의 DUR 의약품입니다: 고령자에서는 근육병증 위험 증가 주의. 복용 전 담당 의사 또는 약사와 반드시 상담하세요.",
        "conflictingMedicationId": null,
        "conflictingItemSeq": null,
        "conflictingItemName": null
      },
      {
        "type": "CONCOMITANT_CONTRAINDICATION",
        "severity": "DANGER",
        "source": "DUR",
        "target": "201900123",
        "message": "현재 복용 중인 [스포라녹스캡슐(이트라코나졸)]과 병용금기입니다: 횡문근융해증 위험 증가. 복용 전 담당 의사 또는 약사와 반드시 상담하세요.",
        "conflictingMedicationId": 205,
        "conflictingItemSeq": "201900123",
        "conflictingItemName": "스포라녹스캡슐(이트라코나졸)"
      }
    ],
    "lastSyncedAt": "2026-11-13T21:30:00+09:00"
  },
  "timestamp": "2026-11-13T21:30:00+09:00"
}
```
  - **`durSummary` 직렬화 규칙**: `DrugDurSummaryResponse`에는 `@JsonInclude(JsonInclude.Include.NON_NULL)`이 적용되어 있으므로 `efficacyGroupName`, `elderlyCautionContent`, `pregnancyTabooContent`는 값이 없을 때 `null` 대신 JSON 키 자체가 생략될 수 있으며, DUR 캐시가 전혀 없으면 `durSummary` 전체가 `null`이다.
  - **공통 `DrugWarningResponse` 확장 규격 (`6.2`, `7.1`, `7.2`, `7.3` 공통)**:
    - `type`: `AGE_CAUTION` | `ALLERGY_CONTRAINDICATION` | `PREGNANCY_CONTRAINDICATION` | `CONCOMITANT_CONTRAINDICATION` | `EFFICACY_DUPLICATION` | `SPLIT_CAUTION` | `DOSAGE_LIMIT` | `DURATION_LIMIT`
    - `severity`: `DANGER` (특정연령대금기·병용금기·임부금기) | `WARNING` (연령라벨주의·노인주의·효능중복·분할주의·알레르기) | `INFO` (용량·기간 참고)
    - `source`: `DUR` | `LABEL_TEXT` | `PROFILE_MEMO`
    - `message`: 구체적 사유 + **담당 의사 또는 약사 상담 권고 문구** 포함
    - `conflictingMedicationId` / `conflictingItemSeq` / `conflictingItemName`: 병용금기·효능군중복 시 충돌 대상 약품 식별자 (단일 약품 주의 시 `null`, `dur-check` 동시 점검 신규 약물 간 충돌 시 `conflictingMedicationId`만 `null`)

---

## 7. Medication API (`com.yakieum.domain.medication`)

### 7.1 복용 약물 등록 (`POST /api/v1/profiles/{profileId}/medications`)
- **권한**: `EDITOR` 이상 (`OWNER` 또는 `CAREGIVER_EDITOR`)
- **Request Body**:
```json
{
  "itemSeq": "202106092",
  "displayName": "해열진통제 (타이레놀 500mg)",
  "groupName": "해열·진통약",
  "dosageAmount": 1.0,
  "dosageUnit": "TABLET",
  "totalQuantity": 30.0,
  "remainingQuantity": 30.0,
  "instructionsMemo": "열이 38도 이상일 때 식후 복용"
}
```
  - `itemSeq`: 선택 (식약처 검색 연동 약물일 때 전달하며, 수기 입력 약물/영양제는 `null` 허용. **Phase 07 Tier 2 경량 동기화**: `itemSeq` 전달 시 등록 응답 및 DUR 평가에 필요한 품목 기본정보(`DrugCache`)와 `DrugDurCache`(DUR 8종 병렬)만 선택 조회하며, 장문 허가 상세 XML 4종 및 `e약은요` 상세 API 호출은 생략한다.)
  - `displayName`, `dosageAmount`(> 0), `dosageUnit`: 필수 (`DosageUnit`: `TABLET`, `CAPSULE`, `PACKET`, `ML`, `DROP`, `PUFF`, `PATCH`, `APPLY`(Phase 13, 회 도포), `GRAM`(Phase 13, g), `OTHER`)
  - `administrationRoute` (Phase 13 선택, 기본 `ORAL`): 투여경로 (`ORAL` | `TOPICAL` | `OPHTHALMIC` | `INHALATION` | `PATCH` | `OTHER`). 미전달 시 `ORAL`로 저장되며, 응답(`MedicationResponse`, `IntakeLogItemResponse`, `IntakeScheduleResponse`, `PrnIntakeLogResponse`, `MedicalSummaryReportResponse.ActiveMedicationItem`)에 함께 반환된다.
  - `groupName`: 선택 (최대 50자; 복용 목적/처방 묶음명 예: `"비염약"`, `"고혈압약"`; 앞뒤 공백은 제거하며 `null` 또는 공백 문자열 입력 시 `null` 저장)
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "복용 약물이 등록되었습니다.",
  "data": {
    "medicationId": 201,
    "profileId": 12,
    "drugInfo": {
      "drugCacheId": 101,
      "itemSeq": "202106092",
      "itemName": "타이레놀정500밀리그람(아세트아미노펜)",
      "etcOtcName": "일반의약품",
      "itemImageUrl": "https://nedrug.mfds.go.kr/..."
    },
    "displayName": "해열진통제 (타이레놀 500mg)",
    "groupName": "해열·진통약",
    "dosageAmount": 1.00,
    "dosageUnit": "TABLET",
    "totalQuantity": 30.00,
    "remainingQuantity": 30.00,
    "lowStockWarning": false,
    "instructionsMemo": "열이 38도 이상일 때 식후 복용",
    "active": true,
    "warnings": [
      {
        "type": "AGE_CAUTION",
        "severity": "WARNING",
        "source": "DUR",
        "target": "SENIOR",
        "message": "고령자(만 65세 이상) 복용 시 주의사항이 포함된 의약품입니다. 복용 전 담당 의사 또는 약사와 반드시 상담하세요.",
        "conflictingMedicationId": null,
        "conflictingItemSeq": null,
        "conflictingItemName": null
      }
    ]
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```
  - `lowStockWarning`: `remainingQuantity != null && remainingQuantity <= dosageAmount * 3` (잔여 3회분 이하)일 때 `true` 반환.

### 7.2 프로필별 복용 약물 목록 조회 (`GET /api/v1/profiles/{profileId}/medications`), 상세 조회 (`GET .../{medicationId}`), 수정 (`PATCH .../{medicationId}`), 비활성화/삭제 (`DELETE .../{medicationId}`)
- **`GET` Query Parameters**:
  - `activeOnly` (선택, 기본 `true`): 활성 약물만 조회 여부
  - `groupName` (선택):
    - 미전달 시 그룹 구분 없이 전체 조회
    - 비어 있지 않은 문자열 전달 시 `.trim()` 기준 해당 그룹 약물만 필터 반환
    - 빈 문자열(`""`) 또는 공백 전달 시 그룹 미지정(`groupName == null`) 약물만 필터 반환
- **DUR 교차 경고 연동 (`7.1`~`7.2` 공통)**: 목록·상세 조회 및 등록/수정 응답의 `warnings`에는 해당 프로필 내 다른 활성 복용 약물(`active = true`)과의 병용금기·효능군중복 DUR 교차 경고가 N+1 없이 배치 조회(`drug_dur_caches`)로 함께 반환된다. **`groupName`으로 목록을 필터링하더라도 교차 경고는 필터링되지 않은 프로필 전체 활성 약물 기준으로 평가한다.**
- **`PATCH`**: `displayName`, `groupName`, `dosageAmount`, `dosageUnit`, `administrationRoute`(Phase 13 선택, `null`이면 기존 값 유지), `totalQuantity`, `remainingQuantity`, `instructionsMemo`, `active` 부분 수정.
  - `groupName`을 요청 본문에서 생략하거나 `null`로 전달하면 기존 그룹명을 유지하며, 빈 문자열(`""` 또는 공백 문자열)을 전달하면 `null`로 초기화해 그룹 지정을 해제한다(`@Size(max = 50)`).
- **`DELETE`**: 복용 기록(`IntakeLog`) 이력 보존을 위해 Soft Delete(`active = false` 및 연결된 활성 스케줄 `active = false` 전환)를 기본으로 수행한다.

### 7.3 (Phase 05 신규 · Phase 07 고도화) 다건 약물 등록 전 DUR·병용금기·효능군중복 일괄 사전 체크 (`POST /api/v1/profiles/{profileId}/medications/dur-check`)
- **권한**: `VIEWER` 이상 (조회성 안전 점검 API)
- **설명**: 처방전으로 여러 약을 한꺼번에 등록하기 직전, 대상 `itemSeqs` 목록 각각에 대한 프로필 맞춤 주의(연령·`pregnantOrNursing` 임부금기·서방정분할·용량/기간·알레르기), **요청 목록 내 신규 약물 상호 간 충돌**, 그리고 **프로필 내 기존 활성 약물과의 병용금기·효능군중복**을 일괄 검사한다.
  - **(Phase 07 Tier 2 선택적 조회 & 다건 병렬 동기화)**: `dur-check`는 점검에 실제로 필요한 **품목 기본정보(`itemSeq`, `itemName`, `etcOtcName`, `mainIngredient`) + `DrugDurCache`(DUR 8종 병렬)**만 선택 조회하며, 불필요한 장문 허가 상세 XML(`EE/UD/NB/PN_DOC_DATA`) 및 `e약은요` 상세 API는 호출하지 않는다. 또한 후보 `itemSeqs`(`1`~`20`건)에 대해 로컬 캐시(`findByItemSeqIn`)를 먼저 배치 조회한 뒤, 미캐시 품목들만 **Virtual Threads로 동시 병렬 동기화**하여 다건 점검 응답 속도를 단축한다.
- **Request Body**:
```json
{
  "itemSeqs": ["200001234", "202106092"],
  "includeActiveMedications": true
}
```
  - `itemSeqs`: 필수 (`@NotEmpty`, 최소 1개 ~ 최대 20개 `itemSeq`; 공백 제거 및 중복 `itemSeq` 제거 후 점검하므로 응답의 `checkedCount`는 중복 제거된 품목 수 기준)
  - `includeActiveMedications`: 선택 (기본값 `true` — 프로필의 현재 활성 복용 약물들과도 교차 검증)
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "DUR 사전 안전 점검이 완료되었습니다.",
  "data": {
    "profileId": 12,
    "checkedCount": 2,
    "activeMedicationCount": 3,
    "hasDangerWarning": true,
    "hasWarning": true,
    "consultationNotice": "금기·주의가 감지된 의약품은 임의로 복용하거나 중단하지 말고, 처방·복용 전 반드시 담당 의사 또는 약사와 상담하세요.",
    "conflicts": [
      {
        "type": "CONCOMITANT_CONTRAINDICATION",
        "severity": "DANGER",
        "sourceItemSeq": "200001234",
        "sourceItemName": "리피토정10밀리그램",
        "targetMedicationId": 205,
        "targetItemSeq": "201900123",
        "targetItemName": "스포라녹스캡슐(이트라코나졸)",
        "existingMedication": true,
        "message": "[리피토정10밀리그램]과 기존 복용 약물 [스포라녹스캡슐(이트라코나졸)]은 병용금기입니다: 횡문근융해증 위험 증가. 복용 전 담당 의사 또는 약사와 반드시 상담하세요."
      }
    ],
    "items": [
      {
        "itemSeq": "200001234",
        "itemName": "리피토정10밀리그램",
        "etcOtcName": "전문의약품",
        "warnings": [
          {
            "type": "CONCOMITANT_CONTRAINDICATION",
            "severity": "DANGER",
            "source": "DUR",
            "target": "201900123",
            "message": "현재 복용 중인 [스포라녹스캡슐(이트라코나졸)]과 병용금기입니다: 횡문근융해증 위험 증가. 복용 전 담당 의사 또는 약사와 반드시 상담하세요.",
            "conflictingMedicationId": 205,
            "conflictingItemSeq": "201900123",
            "conflictingItemName": "스포라녹스캡슐(이트라코나졸)"
          }
        ]
      }
    ]
  },
  "timestamp": "2026-11-13T21:30:00+09:00"
}
```
  - **경고 판정 및 `consultationNotice` 분기 규칙**:
    - `hasDangerWarning`: `items[].warnings` 중 `severity == "DANGER"`가 1건 이상일 때 `true`.
    - `hasWarning`: `items[].warnings`가 비어 있지 않은 약물이 1건 이상일 때 `true`(`WARNING`뿐 아니라 `INFO`도 포함).
    - `consultationNotice`: `hasWarning == true`이면 `"금기·주의가 감지된 의약품은 임의로 복용하거나 중단하지 말고, 처방·복용 전 반드시 담당 의사 또는 약사와 상담하세요."`를 반환하고, `hasWarning == false`이면 기본 문구(`"본 의약품 및 DUR 안전 정보는 참고용입니다. 실제 복용 및 변경·중단 여부는 반드시 담당 의사 또는 약사와 상담하세요."`)를 반환한다.
  - **`conflicts` vs `items` 구조 안내**:
    - `conflicts`: `(type, 약물 쌍)` 기준으로 중복 제거된 교차 충돌 요약 목록(`existingMedication: true`이면 기존 복용 약물과의 충돌이며 `targetMedicationId` 포함, `false`이면 동시 점검 후보 약물 간 충돌이며 `targetMedicationId: null`).
    - `items`: 각 점검 품목의 요약(`itemSeq`, `itemName`, `etcOtcName`만 포함 — `drugCacheId`·`itemImageUrl` 미포함)과 해당 품목 기준 전체 `warnings` 목록.
  - **에러 응답**: 존재하지 않는 `itemSeq`가 포함된 경우 `404 DRUG_NOT_FOUND` 반환, `itemSeqs`가 비었거나 20건을 초과하면 `400 COMMON_INVALID_INPUT` 반환, 외부 API 장애 + 캐시 부재 시 `502 DRUG_EXTERNAL_API_ERROR` 반환.

### 7.4 (Phase 06 신규) 프로필별 약물 그룹명 목록 조회 (`GET /api/v1/profiles/{profileId}/medications/groups`)
- **권한**: `VIEWER` 이상
- **Query Parameter**: `activeOnly` (선택, 기본 `true`)
- **설명**: 해당 프로필의 복용 약물(기본 활성 약물)에 설정된 `groupName` 중 `null`/공백을 제외한 고유 그룹명 목록을 중복 제거 및 오름차순(사전순) 정렬하여 반환한다. 약물 등록·수정 화면의 그룹명 자동완성 및 목록 필터 칩 구성에 사용한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "조회 성공",
  "data": [
    "고혈압약",
    "비염약",
    "해열·진통약"
  ],
  "timestamp": "2026-11-14T15:30:00+09:00"
}
```

---

## 8. IntakeSchedule API (`com.yakieum.domain.schedule`)

### 8.1 하이브리드 복약 스케줄 등록 (`POST /api/v1/profiles/{profileId}/schedules`)
- **권한**: `EDITOR` 이상
- **설명**: [SRS.md](SRS.md) 5.1절에 따라 `TIME_SLOT`, `EXACT_TIME`, `INTERVAL_HOURS` 유형의 스케줄을 생성한다. 당일(`today`)이 복용 기간 및 요일에 포함되면 당일 `IntakeLog`(`PENDING`)도 즉시 보정 생성한다.
- **Request Body (`TIME_SLOT` 예시 - 아침 식후 30분)**:
```json
{
  "medicationId": 201,
  "scheduleType": "TIME_SLOT",
  "timeSlot": "MORNING",
  "mealTiming": "AFTER_MEAL",
  "customPlannedTime": null,
  "intervalHours": null,
  "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
  "startDate": "2026-11-09",
  "endDate": "2026-11-23",
  "alarmEnabled": true
}
```
  - `TIME_SLOT` 선택 시 `customPlannedTime`이 `null`이면 프로필의 해당 슬롯 시각(`07:30`) + `AFTER_MEAL`(`+30분`) = `"08:00:00"`으로 `plannedTime`을 자동 계산한다.
- **Request Body (`EXACT_TIME` 예시 - 매일 새벽 06:00 공복)**:
```json
{
  "medicationId": 202,
  "scheduleType": "EXACT_TIME",
  "timeSlot": null,
  "mealTiming": "EMPTY_STOMACH",
  "customPlannedTime": "06:00",
  "intervalHours": null,
  "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
  "startDate": "2026-11-09",
  "endDate": null,
  "alarmEnabled": true
}
```
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "복약 스케줄이 등록되었습니다.",
  "data": {
    "scheduleId": 301,
    "profileId": 12,
    "medicationId": 201,
    "medicationDisplayName": "해열진통제 (타이레놀 500mg)",
    "medicationGroupName": "해열·진통약",
    "scheduleType": "TIME_SLOT",
    "timeSlot": "MORNING",
    "mealTiming": "AFTER_MEAL",
    "plannedTime": "08:00:00",
    "intervalHours": null,
    "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
    "startDate": "2026-11-09",
    "endDate": "2026-11-23",
    "alarmEnabled": true,
    "active": true
  },
  "timestamp": "2026-11-09T08:00:00+09:00"
}
```

### 8.2 프로필별 복약 스케줄 목록 조회 (`GET /api/v1/profiles/{profileId}/schedules`), 수정 (`PATCH .../{scheduleId}`), 삭제/비활성화 (`DELETE .../{scheduleId}`)
- **`GET` Query Parameter**: `activeOnly` (선택, 기본 `true`), `medicationId` (선택)
- **`PATCH`**: 스케줄 시각/슬롯/식전후/요일/종료일/알림 활성화 여부 수정 (당일 미체크 `PENDING` 로그가 있으면 예정 시각 함께 갱신).
- **`DELETE`**: 스케줄 `active = false` 전환 및 당일 아직 복용 전인 `PENDING`/`SNOOZED` 로그 정리.
- **Phase 06 응답 확장**: `IntakeScheduleResponse`에는 `medicationGroupName`(`String | null`) 필드가 함께 포함된다.

### 8.3 (Phase 06 신규) 복수 시간대·다건 스케줄 일괄 등록 (`POST /api/v1/profiles/{profileId}/schedules/batch`)
- **권한**: `EDITOR` 이상 (`OWNER` 또는 `CAREGIVER_EDITOR`)
- **설명**: 아침·저녁 식후 30분 등 여러 시간대 또는 다건 스케줄(`1`~`30`건)을 **단일 `@Transactional` 경계** 안에서 일괄 검증·생성한다. 기존 단건 등록(`POST .../schedules`, `8.1`절) 계약은 그대로 유지하며, 요청 내 1건이라도 `MEDICATION_NOT_FOUND` 또는 `SCHEDULE_INVALID_CONFIG` 검증에 실패하면 **전체 등록을 롤백**한다(부분 등록 없음). 모두 성공 시 당일 유효 스케줄에 대한 `IntakeLog` 즉시 보정도 일괄 수행한다.
- **Request Body (`IntakeScheduleBatchCreateRequest`)**:
```json
{
  "schedules": [
    {
      "medicationId": 201,
      "scheduleType": "TIME_SLOT",
      "timeSlot": "MORNING",
      "mealTiming": "AFTER_MEAL",
      "customPlannedTime": null,
      "intervalHours": null,
      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
      "startDate": "2026-11-14",
      "endDate": "2026-11-28",
      "alarmEnabled": true
    },
    {
      "medicationId": 201,
      "scheduleType": "TIME_SLOT",
      "timeSlot": "DINNER",
      "mealTiming": "AFTER_MEAL",
      "customPlannedTime": null,
      "intervalHours": null,
      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
      "startDate": "2026-11-14",
      "endDate": "2026-11-28",
      "alarmEnabled": true
    }
  ]
}
```
  - `schedules`: 필수 (`@NotEmpty`, `@Size(min = 1, max = 30)`, 각 원소는 `8.1`절 `IntakeScheduleCreateRequest` 규격과 동일)
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "복약 스케줄 2건이 일괄 등록되었습니다.",
  "data": {
    "createdCount": 2,
    "schedules": [
      {
        "scheduleId": 301,
        "profileId": 12,
        "medicationId": 201,
        "medicationDisplayName": "해열진통제 (타이레놀 500mg)",
        "medicationGroupName": "해열·진통약",
        "scheduleType": "TIME_SLOT",
        "timeSlot": "MORNING",
        "mealTiming": "AFTER_MEAL",
        "plannedTime": "08:00:00",
        "intervalHours": null,
        "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
        "startDate": "2026-11-14",
        "endDate": "2026-11-28",
        "alarmEnabled": true,
        "active": true
      },
      {
        "scheduleId": 302,
        "profileId": 12,
        "medicationId": 201,
        "medicationDisplayName": "해열진통제 (타이레놀 500mg)",
        "medicationGroupName": "해열·진통약",
        "scheduleType": "TIME_SLOT",
        "timeSlot": "DINNER",
        "mealTiming": "AFTER_MEAL",
        "plannedTime": "18:30:00",
        "intervalHours": null,
        "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
        "startDate": "2026-11-14",
        "endDate": "2026-11-28",
        "alarmEnabled": true,
        "active": true
      }
    ]
  },
  "timestamp": "2026-11-14T15:30:00+09:00"
}
```
- **에러 응답**: `schedules`가 비었거나 30건 초과 시 `400 COMMON_INVALID_INPUT`, 프로필 외 약물 또는 미존재 약물 포함 시 `404 MEDICATION_NOT_FOUND`, 스케줄 설정 오류 시 `400 SCHEDULE_INVALID_CONFIG`, 권한 부족 시 `403 PROFILE_ACCESS_DENIED`.

---

## 9. IntakeLog & Adherence Statistics API (`com.yakieum.domain.intake`)

### 9.1 일자별 복약 체크리스트 조회 (`GET /api/v1/profiles/{profileId}/intake-logs`)
- **권한**: `VIEWER` 이상
- **Query Parameter**: `date` (선택, 기본 당일 `YYYY-MM-DD`)
- **동작**: 요청 일자가 당일(또는 미래)인 경우 활성 스케줄 중 누락된 `IntakeLog`를 On-Demand 보정 생성한 뒤, 예정 시각(`scheduledDateTime`) 오름차순으로 정렬하여 반환한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "조회 성공",
  "data": {
    "profileId": 12,
    "profileName": "어머니",
    "date": "2026-11-09",
    "summary": {
      "totalCount": 3,
      "takenCount": 1,
      "pendingCount": 1,
      "snoozedCount": 1,
      "skippedCount": 0,
      "missedCount": 0
    },
    "logs": [
      {
        "logId": 1001,
        "scheduleId": 301,
        "medicationId": 201,
        "medicationDisplayName": "해열진통제 (타이레놀 500mg)",
        "medicationGroupName": "해열·진통약",
        "dosageAmount": 1.00,
        "dosageUnit": "TABLET",
        "timeSlot": "MORNING",
        "mealTiming": "AFTER_MEAL",
        "scheduledDateTime": "2026-11-09T08:00:00+09:00",
        "status": "TAKEN",
        "actualTakenAt": "2026-11-09T08:05:12+09:00",
        "checkedByUserName": "홍길동",
        "snoozeCount": 0,
        "nextSnoozeAt": null,
        "note": "식후 미지근한 물과 복용 완료"
      }
    ]
  },
  "timestamp": "2026-11-09T12:00:00+09:00"
}
```

### 9.2 복약 상태 체크 및 취소 롤백 (`PATCH /api/v1/profiles/{profileId}/intake-logs/{logId}/status`)
- **권한**: `EDITOR` 이상
- **설명**: 원터치 복용 완료(`TAKEN`), 의도적 건너뜀(`SKIPPED`), 또는 체크 실수 시 초기 상태(`PENDING`)로 롤백한다. `TAKEN` 전환 시 약물 잔여 수량을 차감하고, `TAKEN`에서 다른 상태로 롤백 시 잔여 수량을 복원한다.
- **Request Body**:
```json
{
  "status": "TAKEN",
  "actualTakenAt": "2026-11-09T08:05:12+09:00",
  "note": "식후 복용 완료"
}
```
  - `status`: 필수 (`TAKEN` | `SKIPPED` | `PENDING`)
  - `actualTakenAt`: 선택 (`TAKEN`일 때 미입력 시 서버 현재 시각 자동 적용; **오프라인 복약 체크 큐 재전송 시 사용자가 오프라인에서 실제 탭한 시각 ISO-8601 `OffsetDateTime`을 전달하면 해당 시각이 그대로 보존됨**)
- **오프라인 복약 체크 임시 큐잉(`Option 2-B`) 및 재전송 호환 규칙 (Phase 07)**:
  - 오프라인 중 백엔드 스케줄러가 유예 시간 경과로 `status = MISSED`로 자동 전환한 기록이더라도, 온라인 복구 후 `TAKEN` 또는 `SKIPPED` 재전송 요청 시 정상 전이(`MISSED → TAKEN` / `SKIPPED`) 및 `remainingQuantity` 차감이 수행된다.
  - 다른 공동 보호자 기기 또는 직전 타임아웃 요청에 의해 서버 상태가 이미 요청한 `status`와 동일한 경우(`previousStatus == targetStatus`), 백엔드는 `400 INTAKE_INVALID_STATUS_TRANSITION`을 반환하여 약물 잔여 수량 중복 차감/복원을 방지한다. 클라이언트 오프라인 큐는 재전송 시 `200 OK`뿐 아니라 `400 INTAKE_INVALID_STATUS_TRANSITION` 수신 시에도 **"이미 동일 상태로 서버에 반영됨"**으로 간주해 큐에서 제거(Dequeue)하고 최신 체크리스트를 재조회한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "복약 상태가 변경되었습니다.",
  "data": {
    "logId": 1001,
    "previousStatus": "PENDING",
    "currentStatus": "TAKEN",
    "actualTakenAt": "2026-11-09T08:05:12+09:00",
    "checkedByUserId": 1,
    "checkedByUserName": "홍길동",
    "medicationRemainingQuantity": 29.00,
    "lowStockWarning": false
  },
  "timestamp": "2026-11-09T08:05:12+09:00"
}
```
- `TAKEN`으로 신규 전이 시(단, 본인이 아닌 다른 보호자/소유자가 `receiveMissedAlert = true`로 설정된 경우) `CAREGIVER_TAKEN_ALERT` Web Push가 비동기로 발송된다(`10.3`절 참조).

### 9.2-1 (Phase 08 신규) 일괄 복약 상태 체크 (`PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status`)
- **권한**: `EDITOR` 이상
- **설명**: 동시간대 묶음 복용 약물이나 오프라인 큐 일괄 반영 시 `1`~`30`건의 `IntakeLog` 상태를 단일 `@Transactional`로 일괄 변경한다.
- **Request Body**:
```json
{
  "logIds": [1001, 1002, 1003],
  "status": "TAKEN",
  "actualTakenAt": "2026-11-18T08:05:12+09:00",
  "note": "아침 약 일괄 복용"
}
```
  - `logIds`: 필수, `1`~`30`건 (중복 ID는 요청 순서를 유지해 자동 중복 제거)
  - `status`: 필수 (`TAKEN` | `SKIPPED` | `PENDING`)
  - `actualTakenAt`: 선택 (`TAKEN` 신규 전이 시 미입력이면 서버 현재 시각 적용)
- **동작 및 멱등 규칙**:
  - 요청된 `logIds` 중 1건이라도 해당 프로필에 존재하지 않으면 `404 INTAKE_LOG_NOT_FOUND`로 전체 롤백한다.
  - 이미 목표 상태(`previousStatus == targetStatus`)인 항목은 오류로 롤백하지 않고 **멱등 건너뜀(`alreadyUpdated: true`)** 처리하여 잔여 수량 중복 차감/복원을 방지한다.
  - 신규 `TAKEN` 전이 항목이 1건 이상이면 해당 항목들을 묶어 `CAREGIVER_TAKEN_ALERT` Web Push를 비동기 발송한다(`10.3`절 참조).
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "일괄 복약 상태가 변경되었습니다.",
  "data": {
    "targetStatus": "TAKEN",
    "updatedCount": 2,
    "skippedCount": 1,
    "items": [
      {
        "logId": 1001,
        "previousStatus": "PENDING",
        "currentStatus": "TAKEN",
        "alreadyUpdated": false,
        "medicationRemainingQuantity": 29.00,
        "lowStockWarning": false
      },
      {
        "logId": 1002,
        "previousStatus": "TAKEN",
        "currentStatus": "TAKEN",
        "alreadyUpdated": true,
        "medicationRemainingQuantity": 14.00,
        "lowStockWarning": false
      }
    ]
  },
  "timestamp": "2026-11-18T08:05:12+09:00"
}
```

### 9.3 다시 알림(Snooze) 요청 (`POST /api/v1/profiles/{profileId}/intake-logs/{logId}/snooze`)
- **권한**: `EDITOR` 이상
- **설명**: 현재 `PENDING` 또는 `SNOOZED` 상태인 복약 기록에 대해 `snoozeMinutes`(`10` 또는 `30`분) 뒤 재알림을 설정한다. `snoozeCount >= 3`이면 `INTAKE_SNOOZE_LIMIT_EXCEEDED` 에러를 반환한다.
- **Request Body**:
```json
{
  "snoozeMinutes": 10
}
```
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "10분 후 다시 알림이 설정되었습니다.",
  "data": {
    "logId": 1002,
    "status": "SNOOZED",
    "snoozeCount": 1,
    "maxSnoozeCount": 3,
    "nextSnoozeAt": "2026-11-09T12:40:00+09:00"
  },
  "timestamp": "2026-11-09T12:30:00+09:00"
}
```

### 9.4 월간 복약 캘린더 달성 요약 (`GET /api/v1/profiles/{profileId}/intake-logs/calendar`)
- **권한**: `VIEWER` 이상
- **Query Parameters**: `year` (필수, 예: `2026`), `month` (필수, `1`~`12`)
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "조회 성공",
  "data": {
    "profileId": 12,
    "year": 2026,
    "month": 11,
    "days": [
      {
        "date": "2026-11-01",
        "totalCount": 3,
        "takenCount": 3,
        "missedCount": 0,
        "skippedCount": 0,
        "adherenceRate": 100.0,
        "dailyBadge": "ALL_TAKEN"
      },
      {
        "date": "2026-11-02",
        "totalCount": 3,
        "takenCount": 2,
        "missedCount": 1,
        "skippedCount": 0,
        "adherenceRate": 66.7,
        "dailyBadge": "HAS_MISSED"
      }
    ]
  },
  "timestamp": "2026-11-09T12:00:00+09:00"
}
```
  - `dailyBadge`: `ALL_TAKEN`(100% 복용 완료), `PARTIAL`(진행 중/일부 건너뜀), `HAS_MISSED`(미복용 포함), `NONE`(예정 스케줄 없음)

### 9.5 기간별 복약 순응도 통계 리포트 (`GET /api/v1/profiles/{profileId}/statistics/adherence`)
- **권한**: `VIEWER` 이상
- **Query Parameters**: `startDate` (`YYYY-MM-DD`), `endDate` (`YYYY-MM-DD`)
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "조회 성공",
  "data": {
    "profileId": 12,
    "startDate": "2026-11-01",
    "endDate": "2026-11-09",
    "overallAdherenceRate": 92.5,
    "totalScheduledCount": 27,
    "takenCount": 25,
    "missedCount": 1,
    "skippedCount": 1,
    "byMedication": [
      {
        "medicationId": 201,
        "displayName": "해열진통제 (타이레놀 500mg)",
        "groupName": "해열·진통약",
        "totalCount": 9,
        "takenCount": 9,
        "missedCount": 0,
        "adherenceRate": 100.0
      }
    ]
  },
  "timestamp": "2026-11-09T12:00:00+09:00"
}
```

---

## 10. Web Push Notification API (`com.yakieum.domain.notification`)

### 10.1 PWA Web Push 구독 등록 (`POST /api/v1/notifications/subscriptions`)
- **권한**: Authenticated
- **Request Body**:
```json
{
  "endpoint": "https://fcm.googleapis.com/fcm/send/...",
  "p256dh": "BIPUL12DLfytvTajnryr2PRd...",
  "auth": "FPssNDTKnInHVnd...",
  "userAgent": "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)..."
}
```
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Web Push 구독이 등록되었습니다.",
  "data": {
    "subscriptionId": 701,
    "endpoint": "https://fcm.googleapis.com/fcm/send/...",
    "active": true
  },
  "timestamp": "2026-11-09T12:00:00+09:00"
}
```

### 10.2 PWA Web Push 구독 해제 (`DELETE /api/v1/notifications/subscriptions`)
- **권한**: Authenticated
- **Request Body**:
```json
{
  "endpoint": "https://fcm.googleapis.com/fcm/send/..."
}
```
- **Response (`200 OK`)**: `"data": null`

### 10.3 (Phase 06 신규) Web Push 발송 페이로드 (`WebPushPayload`) 및 동시간대 그룹 묶음 알림 규격
백엔드 스케줄러(`IntakeNotificationBatchService`)가 푸시 서버로 발송하는 JSON 문자열 규격이다.

#### 알림 유형별 `body` 및 `tag` 포맷 규칙
1. **그룹명(`groupName`) 지정 단건 (`count == 1`)**: `"[<groupName> · <displayName>]"` 표기 (`instructionsMemo`는 미포함)
   - `INTAKE_REMINDER`: `"어머니님의 [비염약 · 코싹정] 복용 시간입니다."` (`tag`: `intake-reminder-{logId}`)
   - `INTAKE_SNOOZE_REMINDER`: `"어머니님의 [비염약 · 코싹정] 복용 확인을 잊지 마세요."` (`tag`: `intake-snooze-{logId}-{snoozeCount}`)
   - `CAREGIVER_MISSED_ALERT`: `"어머니님이 [비염약 · 코싹정] 복용을 아직 완료하지 않았습니다."` (`tag`: `intake-missed-{logId}`)
2. **그룹명(`groupName`) 지정 다건 동시간대 묶음 (`count >= 2`)**: `"[<groupName> · <대표 displayName> 외 <count-1>건]"` 표기 (대표 약물은 `logId` 오름차순 첫 번째 항목)
   - 묶음 단위(`Option A`):
     - `INTAKE_REMINDER`: `(profileId, scheduledDateTime.toInstant(), groupName)` (`tag`: `intake-reminder-group-{repLogId}`)
     - `CAREGIVER_MISSED_ALERT`: 동일 배치 내 전환 대상 중 `(profileId, scheduledDateTime.toInstant(), groupName)` (`tag`: `intake-missed-group-{repLogId}`)
     - `INTAKE_SNOOZE_REMINDER`: 동일 배치 내 재알림 도래 대상 중 `(profileId, groupName)` (`snoozeCount`는 그룹 내 최댓값, `tag`: `intake-snooze-group-{repLogId}-{maxSnoozeCount}`)
   - `INTAKE_REMINDER` 묶음 예: `"어머니님의 [비염약 · 코싹정 외 2건] 복용 시간입니다."`
   - 묶음에 포함된 모든 `IntakeLog`의 발송/미복용 플래그(`reminderSent`, `snoozeReminderSent`, `MISSED`)는 일괄 갱신된다.
3. **그룹 미지정(`groupName == null`) 약물**: 임의로 묶지 않고 개별 단건으로 기존 `"[<displayName>]"` 포맷을 발송한다.

#### 묶음 발송 `WebPushPayload` JSON 예시 (`sw.js` 호환)
```json
{
  "title": "복약 시간 알림",
  "body": "어머니님의 [비염약 · 코싹정 외 2건] 복용 시간입니다.",
  "url": "/profiles/12/intake-logs",
  "tag": "intake-reminder-group-1001",
  "data": {
    "type": "INTAKE_REMINDER",
    "profileId": 12,
    "intakeLogId": 1001,
    "intakeLogIds": [1001, 1002, 1003],
    "count": 3,
    "groupName": "비염약"
  }
}
```
- `data.intakeLogId`는 기존 Service Worker(`public/sw.js`) 하위 호환을 위해 대표 첫 번째 `logId`를 항상 유지하며, `data.intakeLogIds`, `data.count`, `data.groupName`(미지정 시 `null`)은 단건·묶음 모두에 포함된다(`INTAKE_SNOOZE_REMINDER`에서는 `data.snoozeCount`도 함께 포함).

### 10.4 (Phase 08 신규) 가족 대리 복약 완료 알림 (`CAREGIVER_TAKEN_ALERT`) 규격
- **발송 조건**: `PATCH .../intake-logs/{logId}/status` 또는 `PATCH .../intake-logs/batch-status`에서 `TAKEN`으로 **실제 신규 전이된 기록이 1건 이상**일 때, 프로필 소유자 및 `ACCEPTED` 상태 공유자 중 `receiveMissedAlert == true`인 보호자(**체크 수행 본인 제외**)에게 비동기 발송한다.
- **문구 및 `tag` 포맷**:
  - 단건(`count == 1`): `"어머니님의 [비염약 · 코싹정] 복약을 홍길동님이 완료 기록했습니다."` (`tag`: `intake-taken-{logId}`)
  - 일괄(`count >= 2`): `"어머니님의 [코싹정 외 2건] 복약을 홍길동님이 완료 기록했습니다."` (`tag`: `intake-taken-group-{repLogId}`)
- **`WebPushPayload.data`**:
  - `type`: `"CAREGIVER_TAKEN_ALERT"`, `profileId`, `intakeLogId`(대표 로그 ID), `intakeLogIds`, `count`, `groupName`(공통 그룹명 또는 `null`), `checkedByUserName`

### 10.5 (Phase 09 신규) 알림 세부 수신 설정 및 방해 금지 시간 조회 (`GET /api/v1/notifications/preferences`)
- **권한**: Authenticated
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "알림 설정을 조회했습니다.",
  "data": {
    "pushEnabled": true,
    "quietHoursEnabled": true,
    "quietStartTime": "22:00:00",
    "quietEndTime": "07:00:00",
    "receiveIntakeReminder": true,
    "receiveMissedAlert": true,
    "receiveCaregiverTakenAlert": true,
    "receiveLowStockAlert": true,
    "timezone": "Asia/Seoul"
  },
  "timestamp": "2026-11-19T12:00:00+09:00"
}
```

### 10.6 (Phase 09 신규) 알림 세부 수신 설정 및 방해 금지 시간 수정 (`PATCH /api/v1/notifications/preferences`)
- **권한**: Authenticated
- **설명**: 전달된 필드만 부분 수정한다.
- **Request Body** (모든 필드 선택적):
```json
{
  "pushEnabled": true,
  "quietHoursEnabled": true,
  "quietStartTime": "22:00",
  "quietEndTime": "07:00",
  "receiveIntakeReminder": true,
  "receiveMissedAlert": true,
  "receiveCaregiverTakenAlert": false,
  "receiveLowStockAlert": true
}
```
- **검증 및 동작 규칙**:
  - 최종 상태 기준 `quietHoursEnabled == true`인데 `quietStartTime` 또는 `quietEndTime`이 `null`이거나 두 시각이 동일하면 `400 COMMON_INVALID_INPUT`을 반환한다.
  - 방해 금지 시간은 수신자의 `User.timezone` 기준 현재 시각으로 평가하며, 자정 경계 구간(예: `22:00`~`07:00`)과 주간 구간(예: `13:00`~`15:00`) 모두 지원한다.
  - 방해 금지 시간대에는 단말 Web Push 발송만 억제되며, 활성화된 알림 유형 이벤트는 인앱 알림 이력함(`notification_logs`)에 정상 기록된다.
- **Response (`200 OK`)**: `10.5`와 동일한 응답 구조.

### 10.7 (Phase 09 신규) 인앱 알림 이력함 조회 (`GET /api/v1/notifications`)
- **권한**: Authenticated
- **Query Parameters**:
  - `unreadOnly` (boolean, 선택, 기본값 `false`): `true` 시 미읽음 항목만 필터링
  - `page` (int, 선택, 기본값 `0`), `size` (int, 선택, 기본값 `20`, 최대 `50`)
- **정렬**: `createdAt DESC, id DESC` (최신순)
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "알림 이력을 조회했습니다.",
  "data": {
    "unreadCount": 3,
    "notifications": {
      "content": [
        {
          "notificationId": 9001,
          "profileId": 12,
          "notificationType": "CAREGIVER_TAKEN_ALERT",
          "title": "가족 복약 완료 알림",
          "body": "어머니님의 [비염약 · 코싹정] 복약을 홍길동님이 완료 기록했습니다.",
          "url": "/profiles/12/intake-logs",
          "payload": {
            "type": "CAREGIVER_TAKEN_ALERT",
            "profileId": 12,
            "intakeLogId": 1001,
            "intakeLogIds": [1001],
            "count": 1,
            "groupName": "비염약",
            "checkedByUserName": "홍길동"
          },
          "read": false,
          "readAt": null,
          "createdAt": "2026-11-19T08:35:00+09:00"
        }
      ],
      "page": 0,
      "size": 20,
      "totalElements": 14,
      "totalPages": 1,
      "hasNext": false
    }
  },
  "timestamp": "2026-11-19T12:00:00+09:00"
}
```
- **보관 주기**: 생성 후 30일이 경과한 알림 이력은 매일 `03:00 KST` 정리 스케줄러가 자동 삭제한다.

### 10.8 (Phase 09 신규) 인앱 알림 단건 읽음 처리 (`PATCH /api/v1/notifications/{notificationId}/read`)
- **권한**: Authenticated (본인 수신 알림만 허용)
- **동작 규칙**:
  - 대상 `notificationId`가 미존재하거나 타인 소유이면 `404 NOTIFICATION_NOT_FOUND`를 반환한다.
  - 이미 읽음(`read == true`) 상태인 경우 기존 `readAt`을 유지하며 멱등하게 `200 OK`를 반환한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "알림을 읽음 처리했습니다.",
  "data": {
    "notificationId": 9001,
    "read": true,
    "readAt": "2026-11-19T12:00:00+09:00"
  },
  "timestamp": "2026-11-19T12:00:00+09:00"
}
```

### 10.9 (Phase 09 신규) 인앱 알림 전체 일괄 읽음 처리 (`PATCH /api/v1/notifications/read-all`)
- **권한**: Authenticated
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "미읽음 알림을 모두 읽음 처리했습니다.",
  "data": {
    "updatedCount": 3
  },
  "timestamp": "2026-11-19T12:00:00+09:00"
}
```

### 10.10 (Phase 17 신규) Web Push 테스트 알림 즉시 발송 및 진단 (`POST /api/v1/notifications/test`)
- **권한**: Authenticated (인증 계정별 Rate Limiting 분당 `5`회, 초과 시 `429 COMMON_TOO_MANY_REQUESTS`)
- **Request Body**: 없음
- **동작 규칙**:
  - 인증 사용자 본인의 활성 `PushSubscription` 단말에 `title: "[약이음] 알림 테스트"`, `body: "이 기기에서 약이음 복약 알림을 정상적으로 수신할 수 있습니다."`, `url: "/settings?tab=notifications"`, `tag: "yakieum-test-notification"`, `data.type: "TEST_NOTIFICATION"` 페이로드를 `Encoding.AES128GCM` + `Urgency: HIGH` 규격으로 즉시(제한 시간 대기) 발송한다.
  - 진단 전용 유형(`TEST_NOTIFICATION`)이므로 `notification_logs` 인앱 이력함에는 적재하지 않는다.
  - 방해 금지 시간대(`quietHoursActive == true`)라도 사용자가 명시적으로 요청한 테스트 발송은 즉시 전송해 단말 수신 가능 여부를 검증할 수 있도록 한다(단, `user.pushEnabled == false`이거나 활성 구독이 `0`건이면 발송하지 않고 진단 카운트와 안내 메시지를 반환한다).
  - 만료 단말(`404`/`410 GONE`)이 감지되면 즉시 비활성화하고 `goneCount`에 집계한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "활성 구독 1개 기기로 테스트 알림을 발송했습니다.",
  "data": {
    "vapidEnabled": true,
    "pushEnabled": true,
    "quietHoursActive": false,
    "activeSubscriptionCount": 1,
    "sentCount": 1,
    "failedCount": 0,
    "goneCount": 0
  },
  "timestamp": "2026-11-26T20:55:00+09:00"
}
```

---

## 11. Dashboard API (`com.yakieum.domain.intake`)

### 11.1 (Phase 09 신규) 가족 전체 오늘 복약 대시보드 통합 조회 (`GET /api/v1/dashboard/today`)
- **권한**: Authenticated
- **Query Parameters**:
  - `date` (`YYYY-MM-DD`, 선택): 생략 시 인증 사용자의 `User.timezone` 기준 오늘 날짜
- **동작 규칙**:
  - 사용자가 소유(`OWNER`)하거나 공유 수락(`ACCEPTED`)한 전체 프로필을 한 번에 집계한다(본인 `SELF` 소유 프로필 우선 → 기타 소유 프로필 `id` 오름차순 → 공유 프로필 `id` 오름차순).
  - 각 프로필별 당일 `IntakeLog`를 On-Demand 보정 생성한 뒤 복약 상태별 건수, 달성률(`adherenceRate`), 가장 이른 미완료 예정 시각(`nextPendingTime`), 잔여 3회분 이하 활성 약물 수(`lowStockMedicationCount`)를 반환한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "가족 전체 오늘 복약 대시보드를 조회했습니다.",
  "data": {
    "date": "2026-11-19",
    "totalProfiles": 2,
    "totalPendingCount": 3,
    "totalMissedCount": 1,
    "unreadNotificationCount": 2,
    "profiles": [
      {
        "profileId": 10,
        "profileName": "홍길동",
        "relationship": "SELF",
        "profileImageUrl": null,
        "accessRole": "OWNER",
        "totalCount": 3,
        "takenCount": 2,
        "pendingCount": 1,
        "snoozedCount": 0,
        "missedCount": 0,
        "skippedCount": 0,
        "adherenceRate": 66.7,
        "nextPendingTime": "2026-11-19T19:30:00+09:00",
        "lowStockMedicationCount": 0
      },
      {
        "profileId": 12,
        "profileName": "어머니",
        "relationship": "PARENT",
        "profileImageUrl": "https://media.ttagyulab.com/profiles/12/a1b2c3d4e5f6.jpg",
        "accessRole": "CAREGIVER_EDITOR",
        "totalCount": 4,
        "takenCount": 1,
        "pendingCount": 2,
        "snoozedCount": 0,
        "missedCount": 1,
        "skippedCount": 0,
        "adherenceRate": 25.0,
        "nextPendingTime": "2026-11-19T13:00:00+09:00",
        "lowStockMedicationCount": 1
      }
    ]
  },
  "timestamp": "2026-11-19T12:00:00+09:00"
}
```

---

## 12. PRN · Refill · Symptom API (Phase 10 신규)

> **`Medication` 요청/응답 하위 호환 확장 (`POST`/`PATCH`/`GET .../medications`)**:
> - 요청 선택 필드 추가: `prn` (`boolean`, 기본 `false`), `minIntervalHours` (`1`~`72`, nullable), `maxDailyDoses` (`1`~`24`, nullable)
> - 응답 필드 추가: `prn`, `minIntervalHours`, `maxDailyDoses`, `estimatedDailyConsumption` (활성 정기 스케줄 기반 일평균 소비량, 스케줄 없거나 `remainingQuantity == null`이면 `null`), `daysRemaining` (`Integer`, 소수점 내림, `null` 가능), `estimatedDepletionDate` (`YYYY-MM-DD`, `null` 가능)

### 12.1 (Phase 10 신규) 필요시 복용(PRN) 기록 (`POST /api/v1/profiles/{profileId}/intake-logs/prn`)
- **권한**: `EDITOR` 이상
- **Request Body**:
```json
{
  "medicationId": 205,
  "dosageAmount": 1.00,
  "takenAt": "2026-11-19T14:20:00+09:00",
  "note": "두통 증상으로 복용",
  "force": false
}
```
- `dosageAmount` 생략 시 `Medication.dosageAmount` 기본값 사용, `takenAt` 생략 시 서버 현재 시각(`OffsetDateTime.now()`), `force` 생략 시 `false`.
- **안전 가드 및 부수 효과**:
  - `Medication.prn == false`이면 `400 MEDICATION_NOT_PRN`.
  - 최근 PRN 복용으로부터 `minIntervalHours` 미경과 또는 사용자 `timezone` 기준 당일 PRN 횟수 `>= maxDailyDoses`인 상태에서 `force == false`이면 `409 PRN_SAFETY_GUARD_TRIGGERED` 반환. `force == true`이면 `safetyOverride: true`로 저장.
  - 저장 시 `remainingQuantity` 차감(최소 `0.00`) 및 체크 본인 제외 소유자·보호자에게 `CAREGIVER_TAKEN_ALERT` 비동기 발송.
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "필요시 복용(PRN) 기록을 저장했습니다.",
  "data": {
    "prnLogId": 3001,
    "profileId": 12,
    "medicationId": 205,
    "medicationName": "타이레놀정 500mg",
    "medicationGroupName": "상비약",
    "dosageAmount": 1.00,
    "dosageUnit": "TABLET",
    "takenAt": "2026-11-19T14:20:00+09:00",
    "checkedByUserName": "홍길동",
    "note": "두통 증상으로 복용",
    "safetyOverride": false,
    "remainingQuantity": 9.00
  },
  "timestamp": "2026-11-19T14:20:01+09:00"
}
```

### 12.2 (Phase 10 신규) 필요시 복용(PRN) 이력 조회 (`GET /api/v1/profiles/{profileId}/intake-logs/prn`)
- **권한**: `VIEWER` 이상
- **Query Parameters**:
  - `startDate` (`YYYY-MM-DD`, 선택, 기본값 사용자 `timezone` 기준 오늘)
  - `endDate` (`YYYY-MM-DD`, 선택, 기본값 `startDate`)
- **정렬**: `takenAt DESC, id DESC`
- **Response (`200 OK`)**: `data`는 `12.1` 항목과 동일 구조의 배열(`List<PrnIntakeLogResponse>`).

### 12.3 (Phase 10 신규) 필요시 복용(PRN) 기록 삭제 (`DELETE /api/v1/profiles/{profileId}/intake-logs/prn/{prnLogId}`)
- **권한**: `EDITOR` 이상
- **동작**: 해당 프로필 내 `prnLogId` 미존재 시 `404 PRN_INTAKE_LOG_NOT_FOUND`. 삭제 시 차감했던 `dosageAmount`를 `Medication.remainingQuantity`에 복원한다.
- **Response (`200 OK`)**: `"data": null`

### 12.4 (Phase 10 신규) 약물 재처방·리필 등록 (`POST /api/v1/profiles/{profileId}/medications/{medicationId}/refill`)
- **권한**: `EDITOR` 이상
- **Request Body**:
```json
{
  "addedQuantity": 30.00,
  "updateTotalQuantity": true,
  "memo": "내과 정기 재처방 30일분"
}
```
- `addedQuantity`는 `> 0` 필수, `updateTotalQuantity` 기본값 `true`.
- `remainingQuantity`에 `addedQuantity` 가산(`null`이었다면 `addedQuantity`로 초기화), `lastLowStockAlertDate = null` 리셋, `MedicationRefillLog` 저장.
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "약물 리필이 등록되었습니다.",
  "data": {
    "refillLogId": 4001,
    "medicationId": 201,
    "addedQuantity": 30.00,
    "previousRemaining": 2.00,
    "newRemaining": 32.00,
    "daysRemaining": 32,
    "estimatedDepletionDate": "2026-12-21",
    "recordedByUserName": "홍길동",
    "memo": "내과 정기 재처방 30일분",
    "refilledAt": "2026-11-19T15:00:00+09:00"
  },
  "timestamp": "2026-11-19T15:00:01+09:00"
}
```

### 12.5 (Phase 10 신규) 약물 리필 이력 조회 (`GET /api/v1/profiles/{profileId}/medications/{medicationId}/refills`)
- **권한**: `VIEWER` 이상
- **정렬**: `refilledAt DESC, id DESC`
- **Response (`200 OK`)**: `data`는 리필 이력 항목 배열(`List<MedicationRefillLogResponse>`).

### 12.6 (Phase 10 신규) 복약 이상반응·증상 메모 등록 (`POST /api/v1/profiles/{profileId}/symptoms`)
- **권한**: `EDITOR` 이상
- **Request Body**:
```json
{
  "medicationId": 201,
  "intakeLogId": 1001,
  "occurredAt": "2026-11-19T09:15:00+09:00",
  "severity": "MILD",
  "symptoms": ["속쓰림", "졸림"],
  "memo": "식전 복용 후 30분 뒤 약한 속쓰림 발생"
}
```
- `medicationId`·`intakeLogId`는 선택적이며, 전달 시 해당 프로필 소속 여부를 검증(미존재/타 프로필 `404 MEDICATION_NOT_FOUND` 또는 `404 INTAKE_LOG_NOT_FOUND`). `severity`는 `MILD` | `MODERATE` | `SEVERE`, `symptoms`는 최대 10개 문자열 태그.
- **Response (`201 Created`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "증상·이상반응 기록을 저장했습니다.",
  "data": {
    "symptomLogId": 5001,
    "profileId": 12,
    "medicationId": 201,
    "medicationName": "혈압약",
    "intakeLogId": 1001,
    "occurredAt": "2026-11-19T09:15:00+09:00",
    "severity": "MILD",
    "symptoms": ["속쓰림", "졸림"],
    "memo": "식전 복용 후 30분 뒤 약한 속쓰림 발생",
    "recordedByUserName": "홍길동",
    "createdAt": "2026-11-19T09:20:00+09:00"
  },
  "timestamp": "2026-11-19T09:20:00+09:00"
}
```

### 12.7 (Phase 10 신규) 복약 이상반응·증상 메모 목록 조회 (`GET /api/v1/profiles/{profileId}/symptoms`)
- **권한**: `VIEWER` 이상
- **Query Parameters**:
  - `startDate` (`YYYY-MM-DD`, 선택), `endDate` (`YYYY-MM-DD`, 선택), `medicationId` (`Long`, 선택), `page` (기본 `0`), `size` (기본 `20`, 최대 `50`)
- **정렬**: `occurredAt DESC, id DESC`
- **Response (`200 OK`)**: `PageResponse<SymptomLogResponse>`

### 12.8 (Phase 10 신규) 복약 이상반응·증상 메모 수정 (`PATCH /api/v1/profiles/{profileId}/symptoms/{symptomLogId}`)
- **권한**: `EDITOR` 이상
- **설명**: 전달된 필드(`occurredAt`, `severity`, `symptoms`, `memo`, `medicationId`, `intakeLogId`)를 부분 수정한다. 미존재/타 프로필 `404 SYMPTOM_LOG_NOT_FOUND`.
- **Response (`200 OK`)**: `12.6`과 동일한 단건 응답 구조.

### 12.9 (Phase 10 신규) 복약 이상반응·증상 메모 삭제 (`DELETE /api/v1/profiles/{profileId}/symptoms/{symptomLogId}`)
- **권한**: `EDITOR` 이상
- **설명**: 미존재/타 프로필 `404 SYMPTOM_LOG_NOT_FOUND`.
- **Response (`200 OK`)**: `"data": null`

---

## 13. Medical Report · Insights · Export API (Phase 11 신규)

### 13.1 (Phase 11 신규) 병원·약국 제출용 통합 복약 요약 리포트 (`GET /api/v1/profiles/{profileId}/reports/medical-summary`)
- **권한**: `VIEWER` 이상
- **Query Parameters**:
  - `days` (`int`, 선택, 기본값 `30`, 허용 범위 `1`~`365`; 범위 이탈 시 `400 COMMON_INVALID_INPUT`)
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "병원·약국 제출용 복약 요약 리포트를 조회했습니다.",
  "data": {
    "generatedAt": "2026-11-19T20:00:00+09:00",
    "periodStartDate": "2026-10-21",
    "periodEndDate": "2026-11-19",
    "days": 30,
    "patientInfo": {
      "profileId": 12,
      "name": "어머니",
      "relationship": "PARENT",
      "birthDate": "1955-03-10",
      "age": 71,
      "gender": "FEMALE",
      "pregnantOrNursing": false,
      "allergyMemo": "페니실린 알레르기"
    },
    "activeMedications": [
      {
        "medicationId": 201,
        "displayName": "혈압약",
        "groupName": "고혈압",
        "mainIngredient": "암로디핀베실산염",
        "dosageAmount": 1.00,
        "dosageUnit": "TABLET",
        "prn": false,
        "remainingQuantity": 20.00,
        "daysRemaining": 20,
        "scheduleSummaries": ["아침 식후 30분 (08:30)"],
        "warnings": []
      }
    ],
    "durWarnings": [
      {
        "severity": "WARNING",
        "warningType": "ELDERLY_CAUTION",
        "message": "고령자 주의 성분입니다. 복용 전 담당 의사 또는 약사와 반드시 상담하세요.",
        "relatedMedicationNames": ["혈압약"]
      }
    ],
    "consultationNotice": "복용 중인 의약품에 주의·금기 항목이 포함되어 있습니다. 진료 시 담당 의사 또는 약사에게 본 요약 정보를 제시하고 상담하세요.",
    "adherenceSummary": {
      "totalCount": 60,
      "takenCount": 54,
      "missedCount": 4,
      "skippedCount": 2,
      "adherenceRate": 90.0
    },
    "recentPrnSummary": {
      "totalPrnCount": 3,
      "byMedication": [
        {
          "medicationId": 205,
          "displayName": "타이레놀정 500mg",
          "doseCount": 3,
          "safetyOverrideCount": 0,
          "lastTakenAt": "2026-11-18T14:20:00+09:00"
        }
      ]
    },
    "recentSymptoms": [
      {
        "symptomLogId": 5001,
        "occurredAt": "2026-11-19T09:15:00+09:00",
        "severity": "MILD",
        "symptoms": ["속쓰림"],
        "medicationName": "혈압약",
        "memo": "식전 복용 후 약한 속쓰림"
      }
    ]
  },
  "timestamp": "2026-11-19T20:00:00+09:00"
}
```

### 13.2 (Phase 11 신규) 복약 스트릭 및 취약 시간대 패턴 인사이트 (`GET /api/v1/profiles/{profileId}/statistics/insights`)
- **권한**: `VIEWER` 이상
- **Query Parameters**:
  - `startDate` (`YYYY-MM-DD`, 선택; 생략 시 `endDate - 29일`)
  - `endDate` (`YYYY-MM-DD`, 선택; 생략 시 사용자 `timezone` 기준 오늘; `startDate > endDate` 또는 365일 초과 시 `400 COMMON_INVALID_INPUT`)
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "복약 스트릭 및 시간대별 패턴 인사이트를 조회했습니다.",
  "data": {
    "profileId": 12,
    "startDate": "2026-10-21",
    "endDate": "2026-11-19",
    "currentStreakDays": 5,
    "longestStreakDays": 12,
    "weakestTimeSlot": "DINNER",
    "byTimeSlot": [
      {
        "timeSlot": "MORNING",
        "totalCount": 30,
        "takenCount": 29,
        "missedCount": 1,
        "skippedCount": 0,
        "adherenceRate": 96.7,
        "missRate": 3.3
      },
      {
        "timeSlot": "DINNER",
        "totalCount": 30,
        "takenCount": 21,
        "missedCount": 7,
        "skippedCount": 2,
        "adherenceRate": 70.0,
        "missRate": 23.3
      }
    ]
  },
  "timestamp": "2026-11-19T20:00:00+09:00"
}
```

### 13.3 (Phase 11 신규) 복약 이력 CSV/JSON 백업 내보내기 (`GET /api/v1/profiles/{profileId}/intake-logs/export`)
- **권한**: `VIEWER` 이상
- **Query Parameters**:
  - `startDate` (`YYYY-MM-DD`, **필수**)
  - `endDate` (`YYYY-MM-DD`, **필수**; `startDate <= endDate`, 최대 `366`일 초과 시 `400 COMMON_INVALID_INPUT`)
  - `format` (`csv` | `json`, 선택, 기본값 `csv`, 대소문자 무관; 미지원 형식 `400 COMMON_INVALID_INPUT`)
  - `includePrn` (`boolean`, 선택, 기본값 `true`)
  - `bom` (`boolean`, 선택, 기본값 `true` — CSV 응답 시 UTF-8 BOM `\uFEFF` 포함)
- **Response (`200 OK`)**:
  - **`format=csv`**:
    - `Content-Type: text/csv; charset=UTF-8`
    - `Content-Disposition: attachment; filename="yakieum-intake-{profileId}-{startDate}_{endDate}.csv"`
    - 헤더 컬럼: `type,date,scheduledAt,actualTakenAt,medicationName,groupName,dosageAmount,dosageUnit,status,checkedByUserName,note`
    - 수식 주입 문자(`=`, `+`, `-`, `@`, `\t`, `\r`) 선두 셀 `'` 이스케이프 및 RFC 4180 따옴표 적용.
  - **`format=json`**:
    - `Content-Type: application/json; charset=UTF-8`
    - `Content-Disposition: attachment; filename="yakieum-intake-{profileId}-{startDate}_{endDate}.json"`
    - 표준 `ApiResponse<IntakeExportResponse>` (`profileId`, `startDate`, `endDate`, `includePrn`, `totalCount`, `items[]`) 반환.

---

## 14. Pill Identification · Password Reset · Prescription OCR API (Phase 12 신규)

### 14.1 (Phase 12 신규) 식약처 낱알 식별 검색 (`GET /api/v1/drugs/identify`)
- **권한**: Authenticated
- **Query Parameters**:
  - `shape` (`String`, 선택, 예: `원형`, `타원형`)
  - `color` (`String`, 선택, 예: `하양`, `노랑`)
  - `printFront` (`String`, 선택, 앞면 각인 문자 예: `TY`)
  - `printBack` (`String`, 선택, 뒷면 각인 문자)
  - `page` (`int`, 선택, 기본 `0`), `size` (`int`, 선택, 기본 `20`, 최대 `50`)
  - **필수 제약**: `shape`, `color`, `printFront`, `printBack` 중 최소 1개 이상 non-blank 입력 필수 (모두 비어 있으면 `400 COMMON_INVALID_INPUT`).
- **동작**: Redis 6시간 캐시 조회(Fail-Open) → 미캐시 시 실연동 모드(`MFDS_PILL_ID_ENABLED=true`)에서는 식약처 `MdcinGrnIdntfcInfoService03` 마스터(약 25,500건, 매일 `04:00 KST`·기동 시 비동기 병렬 동기화)를 적재한 로컬 PostgreSQL 카탈로그(`pill_identification_items`, Flyway `V5`, `pg_trgm` GIN 인덱스 5종)에서 `shape`·`color`(`colorClass1` OR `colorClass2`)·`printFront`·`printBack` 대소문자 무관 부분 일치(LIKE 특수문자 이스케이프, `itemName ASC, itemSeq ASC`) SQL 정밀 검색을 수행한다. 카탈로그 초기 적재 전에는 비동기 적재를 트리거하고 외부 클라이언트 폴백 응답을 반환하며(캐시 미저장), 외부 장애 시 `502 DRUG_EXTERNAL_API_ERROR`를 반환한다(키 미설정/로컬·테스트 시 `MockPillIdentificationClient` 하위 호환).
- **Response (`200 OK`)**: `PageResponse<PillIdentifyItemResponse>`
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "낱알 식별 검색을 완료했습니다.",
  "data": {
    "content": [
      {
        "itemSeq": "202106092",
        "itemName": "타이레놀정500밀리그람(아세트아미노펜)",
        "entpName": "한국존슨앤드존슨판매(유)",
        "drugShape": "장방형",
        "colorClass1": "하양",
        "colorClass2": null,
        "printFront": "TYLENOL",
        "printBack": "500",
        "chart": "흰색의 장방형 필름코팅정제",
        "className": "해열.진통.소염제",
        "itemImageUrl": "https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/..."
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1,
    "hasNext": false
  },
  "timestamp": "2026-11-19T21:30:00+09:00"
}
```

### 14.2 (Phase 12 신규) 이메일 비밀번호 재설정 요청 (`POST /api/v1/auth/password-reset/request`)
- **권한**: Public (IP별 Rate Limiting `429 COMMON_TOO_MANY_REQUESTS` 적용)
- **Request Body**:
```json
{
  "email": "user@example.com"
}
```
- **동작**:
  - 계정 열거 공격 방지를 위해 미가입 이메일 또는 소셜 전용(`KAKAO`/`GOOGLE`) 계정이더라도 항상 동일하게 `200 OK`를 반환한다.
  - 실제 `LOCAL` 회원인 경우에만 `SecureRandom` 1회용 토큰을 Redis(`auth:password-reset:{token}`, TTL 15분)에 저장하고 `PasswordResetMailSender`(`Mock`/`SMTP`)로 발송한다.
  - **(Phase 18 고도화)**: 운영 SMTP(`SmtpPasswordResetMailSender`)는 5,000ms 타임아웃 3종·STARTTLS 필수·UTF-8 HTML+Plain-Text 멀티파트(`HtmlUtils.htmlEscape`, 발신자 표시명 `"약이음"`, 기본 링크 `/reset-password?token=...`)로 발송하며, 메일 발송 실패 시 Redis에 저장된 고아 토큰을 즉시 삭제하면서 계정 열거 방지 응답(`200 OK`)을 일관 유지한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "입력하신 이메일로 비밀번호 재설정 안내를 발송했습니다.",
  "data": null,
  "timestamp": "2026-11-19T21:30:00+09:00"
}
```

### 14.3 (Phase 12 신규) 이메일 비밀번호 재설정 확정 (`POST /api/v1/auth/password-reset/confirm`)
- **권한**: Public
- **Request Body**:
```json
{
  "token": "a1b2c3d4e5f6...",
  "newPassword": "NewStrongPassword!123"
}
```
- **동작**:
  - Redis에 해당 토큰이 없거나 만료·기 사용 상태이면 `400 AUTH_PASSWORD_RESET_TOKEN_INVALID`.
  - 유효 시 `newPassword`(`8`~`100`자)를 `BCrypt` 해시로 갱신, Redis 토큰 즉시 삭제(재사용 차단), `RefreshTokenRevokeEvent`(`AFTER_COMMIT`)로 기존 Refresh/Access Token 즉시 무효화.
- **Response (`200 OK`)**: `"data": null`

### 14.4 (Phase 12 신규) 처방전·약봉투 OCR 등록 초안 생성 (`POST /api/v1/profiles/{profileId}/medications/ocr-draft`)
- **권한**: `EDITOR` 이상
- **Request**: `Content-Type: multipart/form-data`
  - `file` (`MultipartFile`, 필수): 허용 MIME `image/jpeg`, `image/png`, `image/webp`, 최대 `10MB` (위반 시 `400 OCR_INVALID_IMAGE`)
- **동작**:
  - 업로드 이미지는 디스크·DB에 저장하지 않고 메모리에서 `PrescriptionOcrClient`(`Mock`/외부 Vision 어댑터)로 추출 직후 폐기한다.
  - 추출 항목마다 `DrugService` 식약처 매칭(`matchedDrug`) 및 매칭된 `itemSeq` 목록에 대한 `MedicationService.checkDurSafety`(`durCheck`)를 자동 수행하여 초안 반환. 외부 장애 시 `502 OCR_EXTERNAL_API_ERROR`.
  - **(Phase 13 고도화)**: `rawMedicationName` 원본은 응답에 그대로 보존하되, 식약처 매칭 시 `_`, `/`, `\`, `-`, `·`, `,` 특수 구분자를 공백으로 치환·연속 공백 축소 후 ① 정규화 전체 문자열 → ② 괄호·함량/단위(`500mg`, `10ml`, `0.5g`, `100mcg`, `%`, `IU` 등) 제거 핵심 품목명 → ③ 첫 의미 토큰(2자 이상) 순으로 중복 없이 3단계 폴백 검색을 수행한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "처방전·약봉투 OCR 초안을 생성했습니다.",
  "data": {
    "provider": "MOCK",
    "items": [
      {
        "rawMedicationName": "타이레놀정 500mg",
        "dosageAmount": 1.00,
        "dosageUnit": "TABLET",
        "dailyDoseCount": 3,
        "durationDays": 3,
        "suggestedTimeSlots": ["MORNING", "LUNCH", "DINNER"],
        "confidence": 0.94,
        "matchedDrug": {
          "itemSeq": "202106092",
          "itemName": "타이레놀정500밀리그람(아세트아미노펜)",
          "entpName": "한국존슨앤드존슨판매(유)",
          "etcOtcName": "일반의약품"
        }
      }
    ],
    "durCheck": {
      "hasDangerWarning": false,
      "consultationNotice": "현재 복용 중인 약물과의 주요 금기 충돌이 감지되지 않았습니다. 복용 전 담당 의사 또는 약사와 상담하세요.",
      "conflicts": [],
      "items": []
    }
  },
  "timestamp": "2026-11-19T21:30:00+09:00"
}
```

---

## 15. Internal Scheduler Trigger API (Phase 17 신규)

> **서버리스 운영 인증 규격**:
> - 모든 `/api/internal/scheduler/**` 엔드포인트는 JWT 대신 전용 요청 헤더 `X-Scheduler-Secret: <SCHEDULER_TRIGGER_SECRET>`를 상수 시간 비교(`MessageDigest.isEqual`)로 검증한다.
> - 서버 환경변수 `SCHEDULER_TRIGGER_SECRET`이 비어 있거나 헤더가 누락·불일치하면 항상 `403 Forbidden`을 반환한다(Fail-Closed).
> - GCP Cloud Scheduler 무료 한도(월 3개 Job) 및 Neon 무료 티어(월 100 CU-hours, 5분 무활동 절전) 보존을 위해 3개 엔드포인트로 구성한다.

### 15.1 (Phase 17 신규) 정시·다시 알림 및 미복용 전환 1분 트리거 (`POST /api/internal/scheduler/tick`)
- **권한**: `X-Scheduler-Secret`
- **호출 주기**: 매 1분 (`* * * * *`, `Asia/Seoul`)
- **동작 규칙**:
  - DB 연결 전 Upstash Redis 키 `yakieum:scheduler:next-due-epoch-sec`를 선조회한다. `now < nextDueEpochSec`이면 DB에 접속하지 않고 `skipped: true`를 즉시 반환한다.
  - 도래 시각 도달 또는 캐시 미스(또는 Redis 장애 Fail-Open) 시 `LOCK_INTAKE_REMINDER` 분산 락 하에 `processDueReminders(now)`(`schedule.alarmEnabled == true && schedule.active == true`)와 `processMissedIntakeLogs(now)`를 수행하고, 응답 반환 전 Web Push 발송 완료를 제한 시간(`awaitDispatchTimeoutMs`) 내 대기한 뒤 다음 도래 시각을 Redis에 갱신한다.
- **Response (`200 OK`) — 유휴 스킵 시**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "예정된 알림 도래 전이므로 DB 조회를 건너뛰었습니다.",
  "data": {
    "skipped": true,
    "lockAcquired": false,
    "remindersSent": 0,
    "missedCount": 0,
    "nextDueEpochSec": 1795694400
  },
  "timestamp": "2026-11-26T20:55:00+09:00"
}
```
- **Response (`200 OK`) — 도래 실행 시**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "정시·다시 알림 및 미복용 점검 배치를 실행했습니다.",
  "data": {
    "skipped": false,
    "lockAcquired": true,
    "remindersSent": 2,
    "missedCount": 1,
    "nextDueEpochSec": 1795701600
  },
  "timestamp": "2026-11-26T21:00:00+09:00"
}
```

### 15.2 (Phase 17 신규) 일일 유지보수(당일 로그 선생성 + 30일 경과 알림 정리) 트리거 (`POST /api/internal/scheduler/daily-maintenance`)
- **권한**: `X-Scheduler-Secret`
- **호출 주기**: 매일 `00:01 KST` (`1 0 * * *`, `Asia/Seoul`)
- **동작 규칙**:
  - `LOCK_DAILY_MATERIALIZE` 하에 `materializeDailyIntakeLogs(now)`를 실행하고, `LOCK_NOTIFICATION_LOG_CLEANUP` 하에 30일 경과 `notification_logs` 정리(`cleanupExpiredNotifications(now)`)를 수행한 뒤 Smart Gate 캐시(`yakieum:scheduler:next-due-epoch-sec`)를 무효화한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "일일 복약 기록 선생성 및 만료 알림 이력 정리를 완료했습니다.",
  "data": {
    "materializedCount": 12,
    "cleanedNotificationCount": 5
  },
  "timestamp": "2026-11-27T00:01:00+09:00"
}
```

### 15.3 (Phase 17 신규) 약물 소진 임박 알림 트리거 (`POST /api/internal/scheduler/low-stock`)
- **권한**: `X-Scheduler-Secret`
- **호출 주기**: 매일 `09:00 KST` (`0 9 * * *`, `Asia/Seoul`)
- **동작 규칙**:
  - `LOCK_LOW_STOCK_ALERT` 하에 `processLowStockAlerts(now)`를 실행해 소진 임박 정기 약물(`daysRemaining <= 3` 또는 `lowStockWarning == true`) 대상자에게 `LOW_STOCK_ALERT` Web Push 및 인앱 알림을 발송한다.
- **Response (`200 OK`)**:
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "소진 임박 알림 배치를 실행했습니다.",
  "data": {
    "lockAcquired": true,
    "alertCount": 1
  },
  "timestamp": "2026-11-27T09:00:00+09:00"
}
```
