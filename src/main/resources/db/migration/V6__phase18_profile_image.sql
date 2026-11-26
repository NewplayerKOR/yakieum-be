-- =============================================================================
-- V6__phase18_profile_image.sql : Phase 18 프로필 아바타 이미지 컬럼 확장
-- (Cloudflare R2 내부 오브젝트 키 및 공개 커스텀 도메인 URL, nullable 무손실 추가)
-- 대상 DB: PostgreSQL 18+ (Hibernate 7 ddl-auto: validate 100% 호환)
-- =============================================================================

ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS profile_image_key VARCHAR(255);

ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS profile_image_url VARCHAR(500);
