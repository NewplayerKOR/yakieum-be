package com.yakieum.domain.drug.entity;

/**
 * 의약품 로컬 캐시({@link DrugCache}) 레코드가 어떤 식약처 공공데이터 출처로 적재되었는지 구분한다 (SRS.md 4.4절).
 */
public enum DrugDataSource {
	/** e약은요(DrbEasyDrugInfoService) 데이터만 적재된 상태이다. */
	EASY_DRUG,
	/** 제품 허가정보(DrugPrdtPrmsnInfoService08) 데이터만 적재된 상태이다. */
	PERMIT_INFO,
	/** 제품 허가정보와 e약은요 데이터를 병합해 적재한 상태이다. */
	HYBRID
}
