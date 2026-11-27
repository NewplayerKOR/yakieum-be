# 약이음 백엔드 (yakieum-back)

약 복용 일정 관리, 복약 여부 기록, 다중 프로필 및 보호자 공유 기능을 지원하는 REST API 서버 저장소입니다.

- **서비스 링크**: https://yakieum.ttagyulab.com

## 프로젝트 소개 및 취지

매일 복용해야 하는 약이 여러 가지이거나 부모님·아이 등 가족의 복약을 함께 챙겨야 하는 경우, 복용 여부를 헷갈리거나 놓치는 일이 자주 발생합니다. 약이음은 정해진 시간에 알림을 받고 간단하게 복약 여부를 기록하며, 필요한 경우 보호자와 복약 현황을 공유할 수 있도록 만든 복약 관리 서비스입니다.

이 저장소는 서비스의 백엔드 애플리케이션(`yakieum-back`)을 담당하며, 별도로 구성된 프론트엔드(`yakieum-front`)에 REST API(`/api`)를 제공하고 데이터베이스·캐시·외부 공공데이터·이메일·알림 연동을 처리합니다.

## 주요 기능

- **인증 및 계정 관리 (`domain/user`)**: 이메일 회원가입(가입 전 6자리 이메일 인증코드 확인 포함), 이메일 로그인, 카카오·구글 OAuth2 로그인, JWT Access Token 및 Redis 기반 Refresh Token 관리, 비밀번호 변경·재설정(SMTP), 회원탈퇴
- **다중 프로필 및 보호자 공유 (`domain/profile`)**: 본인·가족·피보호자 프로필 관리, 프로필 사진 업로드(리사이징 및 EXIF 제거 후 Cloudflare R2 저장), 초대 코드(`YI-XXXX-XXXX`) 기반 보호자 공유 및 권한(`OWNER` · `CAREGIVER_EDITOR` · `VIEWER`) 검증
- **의약품 검색·DUR·낱알 식별 (`domain/drug`)**: 식약처 공공데이터(제품 허가정보·e약은요·DUR 8종·낱알식별 `Service03`) 연동, PostgreSQL·Redis 캐싱 및 낱알 로컬 카탈로그 동기화, 프로필 조건(연령·임부 여부·알레르기·복용 중 약물) 기반 주의·금기 정보 판정
- **약물·스케줄·복약 기록 (`domain/medication`, `domain/schedule`, `domain/intake`)**: 복용 약물(투여경로·그룹명·잔여 수량·리필 이력·소진 예정일) 관리, 처방전 사진 OCR 초안 생성, 시간대 슬롯·지정 시각·시간 간격 스케줄 등록, 일일 복약 단건·일괄 체크, 필요시 복용(PRN) 기록 및 간격·일일 횟수 가드
- **알림 및 서버리스 스케줄링 (`domain/notification`)**: VAPID(`AES128GCM`) 기반 PWA Web Push 구독 관리 및 발송, 알림 유형별 수신 설정·방해 금지 시간·인앱 알림 이력함·테스트 알림 진단, 외부 스케줄러(GCP Cloud Scheduler)용 내부 트리거 API 및 Redis 기반 도래 시각 캐싱
- **대시보드·통계·이상반응·리포트 (`domain/intake`, `domain/symptom`, `domain/report`)**: 가족 전체 오늘 복약 대시보드, 월간 복약 달력, 기간별 순응도·시간대별 패턴 통계, 복약 이상반응·증상 메모, 진료·약국 제시용 복약 요약 리포트 및 복약 이력 CSV/JSON 내보내기

## 기술 스택

| 구분 | 사용 기술 |
| --- | --- |
| Language / Runtime | Java 25 |
| Framework | Spring Boot 4.1.2 (WebMVC, Security, Data JPA, Validation, Mail, Actuator) |
| Database / Migration | PostgreSQL 18, Flyway (`V1`~`V6`), Hibernate |
| Cache / Lock | Redis 7 |
| Auth / Push / Storage / Mail | JJWT, `web-push` (VAPID · AES128GCM), AWS SDK v2 S3 (Cloudflare R2), SMTP |
| External API | 식약처 공공데이터 OpenAPI, Kakao·Google OAuth2, Vision OCR |
| Build / Test / Lint | Gradle (Kotlin DSL), JUnit 5, Checkstyle, JaCoCo |
| Infra / Deploy | Docker, GitHub Actions, GCP Cloud Run, GCP Cloud Scheduler, Neon PostgreSQL, Upstash Redis, Resend |

## 디렉터리 구조

```text
.
├── src/main/java/com/yakieum/
│   ├── domain/
│   │   ├── user/           # 회원, JWT·OAuth2 인증, 이메일 OTP, 비밀번호 재설정
│   │   ├── profile/        # 복용 대상자 프로필, 프로필 이미지, 보호자 공유
│   │   ├── drug/           # 식약처 의약품 검색, DUR, 낱알식별 카탈로그
│   │   ├── medication/     # 복용 약물, 리필 이력, 처방전 OCR 초안
│   │   ├── schedule/       # 복약 스케줄
│   │   ├── intake/         # 일일 복약 기록, PRN, 대시보드, 캘린더, 통계, 내보내기
│   │   ├── notification/   # Web Push, 알림 설정·이력, 내부 스케줄러 트리거
│   │   ├── symptom/        # 이상반응·증상 메모
│   │   └── report/         # 진료·약국 제시용 복약 요약 리포트
│   └── global/
│       ├── common/         # 공통 응답, 페이지네이션, 베이스 엔티티
│       ├── config/         # 보안, CORS, HTTP 클라이언트 설정
│       ├── error/          # 예외 처리 및 표준 ErrorCode
│       ├── security/       # JWT 필터, Rate Limiting
│       └── storage/        # 오브젝트 스토리지(Cloudflare R2 / Mock) 어댑터
└── src/main/resources/
    ├── application.yaml    # 프로파일별 애플리케이션 설정
    └── db/migration/       # Flyway 스키마 마이그레이션 스크립트 (V1~V6)
```
