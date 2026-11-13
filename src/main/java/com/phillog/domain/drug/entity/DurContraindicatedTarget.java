package com.phillog.domain.drug.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * DUR 병용금기 대상 의약품·성분 정보 (DrugDurCache.contraindicatedItems JSONB 원소).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DurContraindicatedTarget(
		String mixtureItemSeq,
		String mixtureItemName,
		String mixtureIngrCode,
		String mixtureIngrName,
		String prohbtContent,
		String remark
) {
}
