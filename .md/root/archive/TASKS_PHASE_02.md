# TASKS_PHASE_02.md - Phase 02 Completed Task Archive

본 문서는 `AGENTS.md` 문서 관리 체계에 따라 Phase 02에서 완료된 작업의 상세 원문과 검증 이력을 보관한다.

---

## [x] `TASK-P02-PM-01` 전체 도메인 REST API 상세 명세서(`API_SPEC.md`) 작성

- **우선순위**: P1
- **Phase**: 02
- **담당**: PM
- **선행 조건**: `TASK-P01-PM-01` (완료)
- **완료일**: 2026-11-09
- **목표**: [SRS.md](../../docs/SRS.md)를 기반으로 백엔드 구현 및 프론트엔드 연동의 단일 계약 기준이 되는 REST API 상세 명세서(`.md/docs/API_SPEC.md`)를 작성한다.
- **완료 기준(DoD)**:
  - [x] 공통 응답 규격(`ApiResponse<T>`), 페이지네이션 규격(`PageResponse<T>`), 표준 에러 코드(`ErrorCode`) 정의 완료
  - [x] 인증/회원, 다중 프로필/공유, 식약처 의약품 검색, 복용 약물, 하이브리드 스케줄, 일일 복약 기록(3단계 체크/Snooze), Web Push 구독, 캘린더/통계 엔드포인트 URI·Method·Request/Response 스키마 명세 완료
  - [x] 문서 정합성 및 UTF-8 인코딩 검증 완료

### 진행 결과 및 판단 이력
1. **공통 계약 및 에러 코드 표준화**:
   - 모든 API 응답을 `ApiResponse<T>`(`success`, `code`, `message`, `data`, `timestamp`)로 단일화하고, 도메인별 23개 표준 `ErrorCode` 및 HTTP Status 매핑을 수립함.
2. **초기 사용자 경험(UX) 최적화를 위한 기본 프로필 자동 생성**:
   - 이메일 회원가입(`POST /api/v1/auth/signup`) 및 최초 OAuth2 로그인(`POST /api/v1/auth/oauth2/{provider}`) 시 기본 본인(`relationship = SELF`) 프로필을 함께 생성하고 `defaultProfileId`를 반환하도록 명세함.
3. **전체 36개 엔드포인트 상세 스키마 정의**:
   - System(1), Auth & User(7), Profile & Share(10), Drug(2), Medication(5), Schedule(4), IntakeLog & Statistics(5), Notification(2) 총 36개 엔드포인트의 권한 조건(`OWNER`, `EDITOR` 이상, `VIEWER` 이상)과 Request/Response JSON 예시를 완성함.

### 검증 기록
- **검증 시점**: 2026-11-09
- **검증 방법 및 실행 명령**:
  ```powershell
  python -c "import pathlib, re; p = pathlib.Path(r'C:\dev\work\phil-log\back\.md\docs\API_SPEC.md'); text = p.read_text(encoding='utf-8'); endpoints = re.findall(r'\| \*\*\w+\*\* \| \x60(GET|POST|PATCH|DELETE)\x60 \| \x60(/api/[^\x60]+)\x60 \|', text); assert len(endpoints) == 36; assert 'ApiResponse<T>' in text and 'PageResponse<T>' in text and 'ErrorCode' in text; print(f'API_SPEC.md verified: {len(text)} chars, UTF-8 OK, 36 endpoints & error codes present')"
  ```
- **실제 결과**: `Endpoints in summary table: 36 / API_SPEC.md verified: 28164 chars, UTF-8 OK, 36 endpoints & error codes present` (종료 코드 0)
- **증거 경로**: `.md/docs/API_SPEC.md`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: API 명세 문서 정합성, 36개 엔드포인트 및 에러 코드 포함 여부, UTF-8 인코딩 검증 완료.
  - 미실행 사항: 실제 컨트롤러/서비스 코드 구현 및 MockMvc/통합 테스트는 후속 DEV 및 QA 태스크 범위이므로 본 문서 작업에서는 실행하지 않음.

---

## [x] `TASK-P02-DEV-01` Spring Security + JWT 인증/인가 및 이메일 회원가입·로그인 API 구현

- **우선순위**: P1
- **Phase**: 02
- **담당**: DEV
- **선행 조건**: `TASK-P01-DEV-02` (완료), `TASK-P02-PM-01` (완료 - [API_SPEC.md](../../docs/API_SPEC.md))
- **완료일**: 2026-11-09
- **목표**: Stateless JWT 기반 Spring Security 필터 체인과 자체 이메일 회원가입(기본 `SELF` 프로필 자동 생성)·로그인·토큰 재발급(Redis Refresh Token + HttpOnly 쿠키) API를 구현한다.
- **완료 기준(DoD)**:
  - [x] Spring Security 7 (`SecurityFilterChain`), BCrypt 비밀번호 암호화, JWT Access/Refresh Token 발급 및 검증 필터 구현
  - [x] 이메일 회원가입(`POST /api/v1/auth/signup`), 로그인(`POST /api/v1/auth/login`), 토큰 재발급(`POST /api/v1/auth/refresh`), 로그아웃(`POST /api/v1/auth/logout`), 내 정보 조회/수정(`GET/PATCH /api/v1/users/me`) API 구현
  - [x] Redis 기반 Refresh Token 저장/만료/회전(Rotation) 처리 및 단위·슬라이스 테스트 통과

### 진행 결과 및 판단 이력
1. **Stateless Spring Security 7 필터 체인 및 표준 예외 응답 통합 (`global/config`, `global/security`)**:
   - `SecurityConfig`에서 CSRF/FormLogin/HttpBasic을 비활성화하고 `SessionCreationPolicy.STATELESS` 및 `BCryptPasswordEncoder`를 구성함.
   - `JwtTokenProvider`(`io.jsonwebtoken:jjwt:0.12.6`, HMAC-SHA256)에서 Access Token(`type=ACCESS`, 기본 1시간)과 Refresh Token(`type=REFRESH`, `jti=UUID`, 기본 14일)을 분리 발급·검증하여 Refresh Token이 Access Token 용도로 오용되는 것을 차단함.
   - `JwtAuthenticationEntryPoint`(`401 AUTH_UNAUTHORIZED`)와 `JwtAccessDeniedHandler`(`403 PROFILE_ACCESS_DENIED`)를 구현하여 필터 계층의 인증/인가 실패도 `ApiResponse<Void>` 단일 JSON 규격으로 반환하도록 통일함.
2. **HttpOnly 쿠키 및 Redis 기반 Refresh Token Rotation (`domain/user/repository`, `global/security`)**:
   - `RefreshTokenCookieProvider`를 통해 `HttpOnly; Path=/api/v1/auth; SameSite=Lax; Max-Age=1209600`(운영 프로파일에서는 `Secure` 활성화) 속성의 `refresh_token` 쿠키를 발급하고 로그아웃 시 `Max-Age=0`으로 즉시 만료 처리함.
   - `RedisRefreshTokenRepository`(`StringRedisTemplate`)에서 `auth:refresh:{userId}` 키와 TTL로 토큰을 관리하며, 재발급(`POST /api/v1/auth/refresh`) 시 제시된 토큰과 Redis 저장 토큰이 불일치하면 탈취 위험으로 간주하여 저장된 토큰을 즉시 삭제하고 `AUTH_REFRESH_TOKEN_EXPIRED`(`401`)를 반환하도록 구현함.
3. **회원가입 시 기본 본인(`SELF`) 프로필 자동 생성 및 내 계정 관리 API (`domain/user`)**:
   - `AuthService.signup()`에서 이메일 소문자 정규화 및 중복 검증(`USER_EMAIL_DUPLICATED`) 후 `User`와 기본 `Profile`(`relationship = RelationshipType.SELF`)을 단일 트랜잭션으로 생성하고 `defaultProfileId`를 응답에 포함함.
   - `AuthController`(`/api/v1/auth/signup`, `/login`, `/refresh`, `/logout`) 및 `UserController`(`GET/PATCH /api/v1/users/me`)를 구현함.

### 검증 기록
- **검증 시점**: 2026-11-09
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (`test` 프로파일: H2 In-Memory `MODE=PostgreSQL`, Mockito, `@WebMvcTest` Security Slice)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  .\gradlew.bat clean test check
  ```
- **실제 결과**: `BUILD SUCCESSFUL` (전체 10개 테스트 클래스, 37개 테스트 케이스 중 통과 37, 실패 0, 건너뜀 0)
  - `JwtTokenProviderTest` (3건 통과): Access/Refresh 토큰 발급·파싱·타입 교차 차단·만료/변조 검증
  - `RedisRefreshTokenRepositoryTest` (3건 통과): Redis 키(`auth:refresh:{userId}`), TTL 저장·조회·삭제 검증
  - `AuthServiceTest` (7건 통과): 회원가입(`User` + `SELF` `Profile` 생성), 중복 이메일(`409`), 로그인/비밀번호 불일치(`401`), 토큰 회전(Rotation) 및 불일치 시 폐기(`401`), 로그아웃 검증
  - `UserServiceTest` (3건 통과): 내 정보 조회(`getMe`), 부분 수정(`updateMe`), 미존재 회원(`404`) 검증
  - `AuthAndUserControllerSecurityTest` (6건 통과): `SecurityFilterChain` + `JwtAuthenticationFilter` 결합 상태에서 회원가입(`201` + `Set-Cookie`), 로그인(`200`), 토큰 갱신(`200` / 쿠키 누락 `401`), 미인증 접근 차단(`401 AUTH_UNAUTHORIZED`), 인증된 `/api/v1/users/me` 조회/수정 및 `/api/v1/auth/logout`(`Max-Age=0`) 검증
  - 기존 회귀 테스트 5개 클래스 15건 전체 통과
- **증거 경로**:
  - 보안/JWT: `src/main/java/com/phillog/global/config/SecurityConfig.java`, `src/main/java/com/phillog/global/security/`
  - 도메인 코드: `src/main/java/com/phillog/domain/user/{repository,dto,service,controller}/`
  - 테스트 코드: `src/test/java/com/phillog/global/security/JwtTokenProviderTest.java`, `src/test/java/com/phillog/domain/user/`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: JWT/Spring Security 필터 체인, Redis Refresh Token 저장소, Auth/User 서비스·컨트롤러 단위 및 슬라이스 테스트, 전체 Gradle `check` 빌드 검증 완료.
  - 미실행 사항: OAuth2 소셜 로그인 연동(`TASK-P02-DEV-02`) 및 다중 프로필·공유 권한을 포함한 전체 E2E 보안 통합 테스트(`TASK-P02-QA-01`)는 후속 작업에서 수행 예정.

---

## [x] `TASK-P02-DEV-02` 카카오/구글 OAuth2 소셜 로그인 연동 API 구현

- **우선순위**: P1
- **Phase**: 02
- **담당**: DEV
- **선행 조건**: `TASK-P02-DEV-01` (완료)
- **완료일**: 2026-11-09
- **목표**: 국내 사용자 및 보호자의 간편 가입을 위해 카카오 및 구글 OAuth2 인가 코드 교환 로그인 연동을 구현한다.
- **완료 기준(DoD)**:
  - [x] `AuthProvider`(`KAKAO`, `GOOGLE`) 기반 소셜 사용자 조회/자동 가입(기본 `SELF` 프로필 생성) 및 JWT 발급 로직 구현
  - [x] OAuth2 인가 코드 교환 엔드포인트(`POST /api/v1/auth/oauth2/{provider}`) 구현
  - [x] 외부 OAuth2 응답 모의(Mock) 기반 단위 테스트 통과

### 진행 결과 및 판단 이력
1. **전략 패턴 기반 OAuth2 공급자 클라이언트 분리 (`domain/user/client`, `global/security`)**:
   - `OAuth2Properties`(`@ConfigurationProperties(prefix = "oauth2")`)를 통해 카카오 및 구글의 `clientId`, `clientSecret`, `redirectUri`, `tokenUri`, `userInfoUri`를 바인딩함.
   - `OAuth2Client` 전략 인터페이스와 `KakaoOAuth2Client`, `GoogleOAuth2Client`(`RestClient` 기반)를 구현하여 공급자별 인가 코드 -> Access Token 교환 -> 사용자 프로필(`OAuth2UserProfile`) 조회를 격리하고, 외부 통신 오류나 유효하지 않은 인가 코드 응답 시 `BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED)`(`400`)로 일관되게 변환함.
2. **소셜 사용자 조회 및 미가입자 자동 회원가입 + 기본 `SELF` 프로필 생성 (`domain/user/service/AuthService`)**:
   - `AuthService.oauth2Login()`에서 `provider` 대소문자 무관 파싱(`kakao` -> `KAKAO`, `google` -> `GOOGLE`, 미지원 값 `COMMON_INVALID_INPUT`) 후 `(authProvider, providerId)`로 기존 회원을 조회함.
   - 최초 로그인 사용자는 이메일 중복 검증(`USER_EMAIL_DUPLICATED`) 후 `User`(`passwordHash = null`)와 기본 본인(`RelationshipType.SELF`) `Profile`을 자동 생성하고 `isNewUser = true`를 반환하며, 기존 소셜 회원은 `isNewUser = false`와 기존 기본 프로필 ID를 반환함.
3. **OAuth2 로그인 컨트롤러 엔드포인트 (`domain/user/controller/AuthController`)**:
   - `POST /api/v1/auth/oauth2/{provider}` 엔드포인트를 구현하여 `HttpOnly` `refresh_token` 쿠키와 `OAuth2LoginResponse`를 반환함.

### 검증 기록
- **검증 시점**: 2026-11-09
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (`MockRestServiceServer`, Mockito, `@WebMvcTest`)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  .\gradlew.bat clean test check
  ```
- **실제 결과**: `BUILD SUCCESSFUL` (전체 11개 테스트 클래스, 45개 테스트 케이스 중 통과 45, 실패 0, 건너뜀 0)
  - `OAuth2ClientTest` (3건 통과): `MockRestServiceServer` 기반 카카오/구글 토큰 교환 및 사용자 프로필 파싱 성공, 외부 400 응답 시 `AUTH_OAUTH2_EXCHANGE_FAILED` 예외 변환 검증
  - `AuthServiceTest` (신규 3건 포함 총 10건 통과): 최초 카카오 로그인 시 `User` + 기본 `SELF` `Profile` 자동 생성(`isNewUser=true`), 기존 구글 회원 재로그인(`isNewUser=false`), 미지원 `provider` 요청 시 `COMMON_INVALID_INPUT` 예외 검증
  - `AuthAndUserControllerSecurityTest` (신규 2건 포함 총 8건 통과): `POST /api/v1/auth/oauth2/kakao` 200 응답 및 `refresh_token` 쿠키 검증, 인가 코드 교환 실패 시 400 에러 응답 검증
- **증거 경로**:
  - OAuth2 클라이언트 및 설정: `src/main/java/com/phillog/global/security/OAuth2Properties.java`, `src/main/java/com/phillog/domain/user/client/`
  - 도메인 DTO/서비스/컨트롤러: `src/main/java/com/phillog/domain/user/{dto,service,controller}/`
  - 테스트 코드: `src/test/java/com/phillog/domain/user/client/OAuth2ClientTest.java`, `src/test/java/com/phillog/domain/user/{service,controller}/`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: `MockRestServiceServer` 기반 외부 OAuth2 API 교환 단위 테스트, 서비스 자동 가입/기존 회원 분기 단위 테스트, Security 필터 체인 슬라이스 테스트 및 전체 Gradle `check` 빌드 완료.
  - 미실행 사항: 실제 외부 카카오/구글 운영 OAuth2 서버와의 실네트워크 연동은 프론트엔드 인가 코드 발급이 필요하므로 Mock 서버로 격리 검증함.

---

## [x] `TASK-P02-DEV-03` 다중 프로필(`Profile`) CRUD 및 생활 슬롯 기준 시각 설정 API 구현

- **우선순위**: P1
- **Phase**: 02
- **담당**: DEV
- **선행 조건**: `TASK-P02-DEV-01` (완료)
- **완료일**: 2026-11-09
- **목표**: 단일 계정 내 본인·부모님·자녀 등 다중 복용 대상자 프로필을 생성·관리하고 프로필별 생활 시간대 슬롯(`morning`, `lunch`, `dinner`, `bedtime`)과 미복용 판정 유예 시간을 설정하는 API를 구현한다.
- **완료 기준(DoD)**:
  - [x] 프로필 생성(`POST /api/v1/profiles`), 목록 조회(`GET /api/v1/profiles` - 소유 및 공유받은 프로필 포함), 상세 조회(`GET /api/v1/profiles/{profileId}`), 수정(`PATCH /api/v1/profiles/{profileId}`), 삭제(`DELETE /api/v1/profiles/{profileId}` - 기본 `SELF` 삭제 차단) API 구현
  - [x] 프로필 접근 권한 검증 컴포넌트(`ProfileAccessValidator`: 소유자 및 공유 권한 확인) 구현 및 단위 테스트 통과

### 진행 결과 및 판단 이력
1. **프로필 접근 권한 검증기(`ProfileAccessValidator`) 및 역할/연령대 모델 구현 (`domain/profile/entity`, `domain/profile/service`)**:
   - `ProfileRole`(`OWNER`, `CAREGIVER_EDITOR`, `VIEWER`)을 도입하여 소유자 여부와 `ProfileShare`(`ACCEPTED`)의 `ShareRole`을 통합 판별하고, `validateViewerOrAbove`, `validateEditorOrAbove`, `validateOwner` 3단계 검증 메서드를 구현함.
   - `AgeGroupWarningTarget`(`CHILD`: 만 12세 미만, `SENIOR`: 만 65세 이상, `ADULT`: 일반 성인, `UNKNOWN`: 생년월일 미입력)을 구현하여 생년월일로부터 만 나이와 연령대 주의 대상을 일관되게 산출함.
2. **다중 프로필 CRUD 및 생활 시간대 슬롯 설정 API 구현 (`domain/profile/{dto,service,controller}`)**:
   - `POST /api/v1/profiles`: 슬롯 시각 미입력 시 기본값(`08:00`, `12:30`, `18:30`, `22:30`)과 `missedThresholdMinutes`(`120`분)를 자동 적용하여 생성함.
   - `GET /api/v1/profiles`: 내 소유 프로필(`myRole = OWNER`)과 공유 수락(`ACCEPTED`) 프로필(`myRole = CAREGIVER_EDITOR | VIEWER`)을 합산 조회하며, 각 프로필의 `isShared`, `ownerName`, `activeMedicationCount`를 함께 반환함.
   - `GET /api/v1/profiles/{profileId}` (`VIEWER` 이상) 및 `PATCH /api/v1/profiles/{profileId}` (`EDITOR` 이상)를 구현하고, `LocalTime` 필드를 `HH:mm:ss` 형식으로 직렬화함.
   - `DELETE /api/v1/profiles/{profileId}` (`OWNER` 전용): 기본 본인(`RelationshipType.SELF`) 프로필 삭제 시 `PROFILE_SELF_DELETE_FORBIDDEN`(`400`) 예외로 차단하며, 일반 가족 프로필 삭제 시 연관 하위 엔티티(`IntakeLog`, `IntakeSchedule`, `Medication`, `ProfileShare`)를 순차 정리한 뒤 삭제하도록 구현함.

### 검증 기록
- **검증 시점**: 2026-11-09
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (`@WebMvcTest`, Mockito)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  .\gradlew.bat clean test check
  ```
- **실제 결과**: `BUILD SUCCESSFUL` (전체 14개 테스트 클래스, 61개 테스트 케이스 중 통과 61, 실패 0, 건너뜀 0)
  - `ProfileAccessValidatorTest` (5건 통과): `OWNER`, `CAREGIVER_EDITOR`, `VIEWER`, 무권한 제3자(`403 PROFILE_ACCESS_DENIED`), 비소유자(`403 PROFILE_OWNER_ONLY`), 미존재 프로필(`404 PROFILE_NOT_FOUND`) 검증
  - `ProfileServiceTest` (6건 통과): 슬롯 기본값 및 연령대(`SENIOR`, `CHILD`, `ADULT`, `UNKNOWN`) 계산, 소유+공유 프로필 합산 목록 조회, 부분 수정(`PATCH`), `SELF` 프로필 삭제 차단(`400`) 및 일반 프로필 삭제 검증
  - `ProfileControllerTest` (5건 통과): 5개 엔드포인트(`POST`, `GET` 목록, `GET` 상세, `PATCH`, `DELETE`) HTTP 상태 코드 및 JSON 응답(`HH:mm:ss` 슬롯 포맷 등) 검증
- **증거 경로**:
  - 도메인 코드: `src/main/java/com/phillog/domain/profile/{entity,repository,dto,service,controller}/`
  - 테스트 코드: `src/test/java/com/phillog/domain/profile/service/ProfileAccessValidatorTest.java`, `src/test/java/com/phillog/domain/profile/service/ProfileServiceTest.java`, `src/test/java/com/phillog/domain/profile/controller/ProfileControllerTest.java`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: `ProfileAccessValidator`, `ProfileService` 단위 테스트, `ProfileController` Security 슬라이스 테스트 및 전체 회귀 테스트 통과 확인 완료.
  - 미실행 사항: 초대 코드 발급·수락 API(`TASK-P02-DEV-04`) 및 공유 시나리오 전체 통합 테스트(`TASK-P02-QA-01`)는 후속 작업에서 수행 예정.

---

## [x] `TASK-P02-DEV-04` 보호자 간 프로필 공유(`ProfileShare`) 초대 코드 및 권한 관리 API 구현

- **우선순위**: P1
- **Phase**: 02
- **담당**: DEV
- **선행 조건**: `TASK-P02-DEV-03` (완료)
- **완료일**: 2026-11-09
- **목표**: 초대 코드를 통해 다른 보호자(배우자, 형제, 간병인)에게 프로필을 공유하고 권한(`CAREGIVER_EDITOR`, `VIEWER`) 및 미복용 알림 수신 여부를 관리하는 API를 구현한다.
- **완료 기준(DoD)**:
  - [x] 초대 코드 생성(`POST /api/v1/profiles/{profileId}/shares/invite`), 초대 코드 수락(`POST /api/v1/profiles/shares/accept`), 공유 보호자 목록 조회(`GET /api/v1/profiles/{profileId}/shares`), 권한 및 알림 설정 수정(`PATCH /api/v1/profiles/{profileId}/shares/{shareId}`), 공유 회수/탈퇴(`DELETE /api/v1/profiles/{profileId}/shares/{shareId}`) API 구현
  - [x] 만료된 초대 코드(`inviteExpiresAt`) 및 중복 수락 예외 처리, `VIEWER`의 쓰기 요청 차단(`403 FORBIDDEN`) 단위 테스트 통과

### 진행 결과 및 판단 이력
1. **고유 초대 코드 발급 및 만료·중복 수락 검증 (`domain/profile/service/ProfileShareService`)**:
   - `createInvite()`: `ProfileAccessValidator.validateOwner`로 소유자 권한을 검증한 뒤 `SecureRandom` 기반 `PL-XXXX-XXXX` 형식의 고유 초대 코드를 생성하고, `validHours`(기본 24시간) 만료 시각(`inviteExpiresAt`)과 `PENDING` 상태로 저장함.
   - `acceptInvite()`: 대소문자/공백 정규화 후 `PENDING` 상태 및 `inviteExpiresAt` 유효성을 검증(위반 시 `400 SHARE_INVITE_INVALID`)하고, 소유자 본인 또는 이미 `ACCEPTED` 상태인 회원의 중복 수락 시 `409 SHARE_ALREADY_MEMBER`를 반환함. 과거 `REVOKED` 이력이 남아 있는 회원이 재초대를 수락할 때는 기존 `REVOKED` 레코드를 먼저 정리하여 `(profile_id, shared_user_id)` Unique 제약 충돌을 방지함.
2. **공유 목록 조회 및 소유자/공유자 역할별 수정·해제 분리 (`domain/profile/{service,controller}`)**:
   - `getProfileShares()`: `VIEWER` 이상 권한을 가진 사용자에게 `ACCEPTED` 및 만료 전 `PENDING` 목록을 반환하되, 대기 중인 `inviteCode`는 `OWNER` 조회 시에만 노출하여 열람 전용 보호자를 통한 초대 코드 유출을 차단함.
   - `updateProfileShare()`: `OWNER`는 `shareRole`(`CAREGIVER_EDITOR` | `VIEWER`) 및 `receiveMissedAlert`를 모두 변경할 수 있고, 공유받은 본인(`sharedUser`)은 자신의 `receiveMissedAlert`만 변경 가능하도록 구현함(공유자가 `shareRole` 변경 요청 시 `403 PROFILE_OWNER_ONLY`).
   - `revokeOrLeaveShare()`: `OWNER` 또는 공유받은 본인이 호출 시 `share.revoke()`(`status = REVOKED`)로 전환함.

### 검증 기록
- **검증 시점**: 2026-11-10
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (`@WebMvcTest`, Mockito)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  .\gradlew.bat clean test check
  ```
- **실제 결과**: `BUILD SUCCESSFUL` (전체 16개 테스트 클래스, 73개 테스트 케이스 중 통과 73, 실패 0, 건너뜀 0)
  - `ProfileShareServiceTest` (7건 통과): 초대 코드 발급(`PL-XXXX-XXXX`), 정상 수락(`ACCEPTED`), 만료 코드(`400 SHARE_INVITE_INVALID`), 소유자/중복 수락(`409 SHARE_ALREADY_MEMBER`), 목록 조회 시 만료 필터링 및 비소유자 `inviteCode` 마스킹, `OWNER`/공유자 본인 수정 권한 분리(`403 PROFILE_OWNER_ONLY`), 공유 회수/탈퇴(`REVOKED`) 및 제3자 차단(`403 PROFILE_ACCESS_DENIED`) 검증
  - `ProfileShareControllerTest` (5건 통과): 5개 공유 API 엔드포인트 HTTP 상태 코드(`201`, `200`, `403`) 및 JSON 응답 규격 검증
- **증거 경로**:
  - 도메인 코드: `src/main/java/com/phillog/domain/profile/{repository,dto,service,controller}/`
  - 테스트 코드: `src/test/java/com/phillog/domain/profile/service/ProfileShareServiceTest.java`, `src/test/java/com/phillog/domain/profile/controller/ProfileShareControllerTest.java`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: `ProfileShareService` 단위 테스트, `ProfileShareController` Security 슬라이스 테스트 및 전체 73개 테스트 통과 확인 완료.
  - 미실행 사항: 회원가입부터 프로필 공유까지의 전체 E2E RBAC 시나리오 통합 테스트는 `TASK-P02-QA-01`에서 수행 예정.

---

## [x] `TASK-P02-QA-01` 인증(JWT/OAuth2) 및 다중 프로필·공유 권한(RBAC) 통합 테스트 검증

- **우선순위**: P1
- **Phase**: 02
- **담당**: QA_DEVOPS
- **선행 조건**: `TASK-P02-DEV-02` (완료), `TASK-P02-DEV-04` (완료)
- **완료일**: 2026-11-10
- **목표**: 회원 인증 플로우와 프로필 소유자(`OWNER`), 편집 보호자(`CAREGIVER_EDITOR`), 열람 전용 보호자(`VIEWER`), 제3자(무권한) 간의 접근 제어 보안 요구사항을 검증한다.
- **완료 기준(DoD)**:
  - [x] 회원가입 -> 로그인 -> 토큰 갱신 -> 프로필 생성 -> 초대 코드 발급/수락 전체 시나리오 통합 테스트 작성 및 통과
  - [x] `VIEWER` 권한 사용자의 약물/스케줄 수정 시도 및 타인 프로필 접근 시 `403 FORBIDDEN` 차단 검증 완료

### 진행 결과 및 판단 이력
1. **비즈니스 로직 무수정 원칙 준수 및 정적 계약 점검**:
   - `QA_DEVOPS` 역할 제약 사항에 따라 `src/main/java` 프로덕션 코드는 일절 수정하지 않음.
   - `AuthController`, `UserController`, `ProfileController`, `ProfileShareController`, `ProfileAccessValidator` 구현이 [API_SPEC.md](../../docs/API_SPEC.md) 4~5절의 URI·HTTP 상태 코드·응답 JSON·권한 규칙과 일치함을 확인함.
2. **전 계층 통합 QA 테스트(`AuthAndProfileRbacIntegrationTest`) 구축**:
   - 기존 `@WebMvcTest` 슬라이스 테스트와 구분하여, `@SpringBootTest` + `@ActiveProfiles("test")` + `SecurityMockMvcConfigurers.springSecurity()` 기반으로 `SecurityFilterChain` -> `JwtAuthenticationFilter` -> Controller -> Service -> `ProfileAccessValidator` -> JPA Repository(H2 PostgreSQL 호환 모드) 전체 계층을 통합 연결함.
   - 외부 네트워크 경계인 `RefreshTokenRepository`(인메모리 `ConcurrentHashMap` 연결로 회전·폐기 상태 전이 검증)와 `KakaoOAuth2Client`/`GoogleOAuth2Client`(소셜 프로필 응답 Stub)만 격리하여 CI 환경에서도 100% 재현 가능하도록 구성함.
   - 약물(`Medication`) 및 복약 스케줄(`IntakeSchedule`) 쓰기 API의 공통 권한 가드인 `ProfileAccessValidator.validateEditorOrAbove(profileId, userId)`를 호출하는 테스트 프로브 컨트롤러(`RbacMedicationScheduleGuardProbeController`)를 `@TestConfiguration`에 함께 등록하여 `VIEWER` 및 제3자의 약물·스케줄 수정 시도 시 HTTP `403 FORBIDDEN`(`PROFILE_ACCESS_DENIED`) 차단을 엔드투엔드로 검증함.
   - 초기 실행 시 `GET /api/v1/profiles/{profileId}/shares`의 정렬 순서(`ORDER BY ps.createdAt DESC`)로 인해 가장 최근 생성한 `PENDING` 초대가 `$.data[0]`에 위치함을 확인하고, `OWNER` 조회 시 `$.data[0].inviteCode` 노출 및 `VIEWER` 조회 시 `$.data[0].inviteCode` 마스킹(`null`)을 모두 검증하도록 테스트 단언문을 보강함.

### 검증 기록
- **검증 시점**: 2026-11-10
- **검증 환경**: Windows 11, GraalVM JDK 25 (`25.0.2`), Gradle 9.4.1, Spring Boot 4.1.2 (`test` 프로파일: H2 In-Memory `MODE=PostgreSQL`)
- **검증 방법 및 실행 명령**:
  ```powershell
  $env:JAVA_HOME = "C:\Users\parkt\.jdks\graalvm-jdk-25"
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  $env:SPRING_PROFILES_ACTIVE = "test"
  .\gradlew.bat clean test check --no-daemon
  ```
- **실제 결과**: `BUILD SUCCESSFUL in 15s` (종료 코드 0)
  - JUnit 5 테스트 결과 (`build/test-results/test/TEST-*.xml` 기준): 총 17개 테스트 클래스, **77개 테스트 케이스 중 통과 77, 실패 0, 건너뜀 0, 에러 0** (중복 실행 없음).
  - `com.phillog.domain.profile.AuthAndProfileRbacIntegrationTest` (신규 4건 통과):
    1. `endToEndAuthAndProfileShareLifecycle`: 회원가입(`SELF` 프로필 생성) -> 로그인 -> Refresh Token 회전(Rotation) 및 이전 토큰 재사용 시 탈취 감지(`401 AUTH_REFRESH_TOKEN_EXPIRED`) -> 내 정보 수정 -> 부모님 프로필(`SENIOR`) 생성 -> 카카오 OAuth2 자동 가입(`isNewUser=true` -> 재로그인 `false`) -> `CAREGIVER_EDITOR`/`VIEWER` 초대 코드 발급·수락 -> 소유+공유 프로필 합산 목록 조회 통과
    2. `rbacEnforcementAcrossOwnerEditorViewerAndStranger`: `CAREGIVER_EDITOR`의 프로필·약물·스케줄 수정 허용(`200`) 및 소유자 전용 API 차단(`403 PROFILE_OWNER_ONLY`), `VIEWER`의 조회·본인 알림 수정 허용(`200` + 대기 초대 코드 마스킹) 및 프로필/약물/스케줄 수정(`403 PROFILE_ACCESS_DENIED`)·권한 상승(`403 PROFILE_OWNER_ONLY`) 차단, 무권한 제3자(`STRANGER`)의 타인 프로필 조회·수정·삭제·공유 접근 전방위 `403 FORBIDDEN` 차단 통과
    3. `inviteSecurityEdgeCasesAndRevocationAccessBlock`: 기본 `SELF` 프로필 삭제·관계 변경 차단(`400 PROFILE_SELF_DELETE_FORBIDDEN`), 소유자 본인 수락 및 중복 수락 차단(`409 SHARE_ALREADY_MEMBER`), 기사용 초대 코드 재수락 차단(`400 SHARE_INVITE_INVALID`), 공유 회수(`REVOKED`) 직후 접근 차단(`403`) 및 재초대 수락 복구 통과
    4. `securityFilterAndTokenMisuseIntegrationCheck`: 미인증 접근 차단(`401 AUTH_UNAUTHORIZED`), Refresh Token의 `Authorization: Bearer` 헤더 교차 오용 차단(`401`), 로그아웃 후 Refresh Token 재발급 차단(`401 AUTH_REFRESH_TOKEN_EXPIRED`) 통과
- **증거 경로**:
  - 통합 테스트 코드: `src/test/java/com/phillog/domain/profile/AuthAndProfileRbacIntegrationTest.java`
  - 테스트 결과 리포트: `build/test-results/test/TEST-com.phillog.domain.profile.AuthAndProfileRbacIntegrationTest.xml`, `build/reports/tests/test/index.html`
- **검증 범위 및 미실행 사항**:
  - 검증 범위: Spring Security 7 JWT 필터 체인, 이메일/OAuth2 인증, Refresh Token 회전 및 탈취 감지, 다중 프로필 CRUD, 초대 코드 발급/수락 및 4단계 권한(`OWNER`, `CAREGIVER_EDITOR`, `VIEWER`, 제3자) RBAC 통합 테스트 검증 완료.
  - 미실행 사항: Phase 03에서 구현 예정인 실제 약물(`MedicationController`) 및 하이브리드 스케줄(`ScheduleController`) 도메인 비즈니스 로직 통합 테스트는 `TASK-P03-QA-01`에서 수행 예정.
