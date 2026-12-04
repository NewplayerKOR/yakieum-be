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

## 성능 및 안정성 검증 요약

로컬 PostgreSQL `18.7` · Redis `7` · 지연 모의 HTTP 서버 실구동 환경(GraalVM JDK 25, Spring Boot `4.1.2`, `prod` 프로파일)에서 핵심 아키텍처 5종과 동시성·SQL·외부 연동 개선 전후를 정량 계측했습니다. 상세 `EXPLAIN (ANALYZE, BUFFERS)` 원문, 측정 조건 및 재현 명령은 [PERFORMANCE_BENCHMARK.md](.md/docs/PERFORMANCE_BENCHMARK.md)에서 확인할 수 있습니다.

### 주요 아키텍처 정량 실측

| 영역 | 측정 조건 | 핵심 실측 결과 |
| --- | --- | --- |
| 낱알 식별 검색 (`pg_trgm` GIN + Redis) | 실 식약처 마스터 25,513건 (`Q1`·`Q2`) | SQL `Seq Scan` 대비 **10.16×~14.22× 단축**(버퍼 `-92.9%~-98.1%`), Redis HIT **`p95 2.14 ms` · DB SQL `0건`** (`C=10` `2,473.85 RPS`) |
| 식약처 DUR 병렬화 · HikariCP · SWR | 지연 모의 서버(`250ms` / `800ms`), `pool=5` | DUR 8종 Virtual Threads **`2,006.10 ms → 274.15 ms` (7.32×)**; 100동시 외부 I/O 중 일반 DB API `p95 11.16 ms` · `pending=0`; SWR 만료 응답 **`p50 7.27 ms` (110×)** · 동시 중복 방지 |
| 서버리스 스케줄러 Smart Gate (Zero-DB) | 유휴 틱 100회 vs DB 우회 50회 | 유휴 틱 **`p50 1.25 ms` (11.01×)** · **Hibernate SQL / HikariCP / `pg_stat_database` 삼중 `0건`** (일 3회 알림 기준 월 43,200틱 중 **99.79%** Zero-DB 차단) |
| 프로필 이미지 전처리 (`ProfileImageProcessor`) | 4K EXIF JPEG / FHD PNG 4종 (50회) | 4K JPEG `4.01 MB → 66.8 KB` (**`-98.33%`**), EXIF·GPS 메타데이터 완전 제거(`0건`), 알파 PNG 투명도 보존 |
| 핵심 API · 일괄 처리 · Rate Limit | 4프로필 대시보드, 10건 일괄 체크, IP 한도 | `dashboard/today` `C=10` `355.34 RPS`(SQL 7건); `batch-status`(10건) vs 단건 10회 **`p50 7.36×`** · SQL `-72%` · 알림 `-90%`; IP Rate Limit `429` 동시 버스트 오차 `0건` |

### 동시성 · SQL · 외부 연동 개선 (Before vs After)

| 개선 항목 | Before (결함·병목 재현) | After (동일 조건 재측정) |
| --- | --- | --- |
| 동시 복약 체크 정합성 (`PESSIMISTIC_WRITE` 2단계 잠금) | 20스레드 동일 로그 `200 OK` 10~16건·중복 알림 최대 15건; 동일 약물 10로그 `remQty=99.00` (**Lost Update `+9.00`**) | 5/5 라운드 **`200 OK` 1건·`400` 19건**, **`remQty=90.00` (오차 `0.00`)**, 중복 알림·데드락 **`0건`** |
| `HikariCP(pool=5)` 커넥션 풀 Self-Deadlock 해소 | `AFTER_COMMIT` → `REQUIRES_NEW` 중첩으로 10스레드 시 **`30,076.52 ms`** 정지, `500` 50%, 타임아웃 12건, 알림 8/10 유실 | Virtual Thread + 트랜잭션 바깥 AOP 대기로 평균 **`73.63 ms` (408.5×)**, **`200 OK` 10/10**, 타임아웃·유실 **`0건`** |
| 낱알 검색 캐시 미스 `SELECT COUNT(*)` 제거 | 매 캐시 미스 25,513행 풀카운트(`1.650 ms`), `Q1` SQL 2회 / `Q2` SQL 3회, `C=10` 미스 `p95 50.32 ms` | 매칭 `>0` 시 존재 확인 생략(`Q1` 1회 / `Q2` 2회), 0건 시 `LIMIT 1` **`0.022 ms` (75×)**, `C=10` 미스 **`p95 25.47 ms` (`-49.4%`) · RPS `+36.4%`** |
| 식약처 낱알 마스터 `serviceKey` URL 인코딩 수정 | `+`/`/`/`=` 미인코딩으로 1페이지 `HTTP 403` 중단 (`0건`) | URI 템플릿 변수 확장 적용 후 앱 기동 자동 동기화 **256/256페이지 `HTTP 200 OK` · 25,517건 (`13.14초`)** |

- **품질 기준선**: `.\gradlew.bat clean check jacocoTestReport bootJar` 기준 **103개 클래스 / 466개 테스트 100% 통과**, Checkstyle `main`/`test` `0건`, JaCoCo Line `91.55%` · Instruction `92.71%` · Branch `72.60%`.
