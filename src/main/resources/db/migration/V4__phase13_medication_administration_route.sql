-- =============================================================================
-- V4__phase13_medication_administration_route.sql : Phase 13 외용제 투여경로 및 도포 단위 확장
-- (AdministrationRoute 6종 추가, DosageUnit APPLY/GRAM 추가 총 10종)
-- 대상 DB: PostgreSQL 18+ (Hibernate 7 ddl-auto: validate 100% 호환)
-- =============================================================================

-- 1. medications 테이블에 administration_route 컬럼 추가 (기존 데이터 무손실 ORAL 기본값 적용)
ALTER TABLE medications
    ADD COLUMN IF NOT EXISTS administration_route VARCHAR(30) NOT NULL DEFAULT 'ORAL';

ALTER TABLE medications
    DROP CONSTRAINT IF EXISTS medications_administration_route_check;

ALTER TABLE medications
    ADD CONSTRAINT medications_administration_route_check
        CHECK (administration_route IN ('ORAL', 'TOPICAL', 'OPHTHALMIC', 'INHALATION', 'PATCH', 'OTHER'));

-- 2. medications.dosage_unit CHECK 제약에 APPLY(회 도포), GRAM(g) 추가 (총 10종)
ALTER TABLE medications
    DROP CONSTRAINT IF EXISTS medications_dosage_unit_check;

ALTER TABLE medications
    ADD CONSTRAINT medications_dosage_unit_check
        CHECK (dosage_unit IN ('TABLET', 'CAPSULE', 'PACKET', 'ML', 'DROP', 'PUFF', 'PATCH', 'APPLY', 'GRAM', 'OTHER'));
