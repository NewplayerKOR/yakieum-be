package com.yakieum.domain.medication.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 다건 약물 등록 전 일괄 DUR 사전 안전 점검 요청 DTO이다 (API_SPEC.md 7.3절).
 *
 * <p>단건 요청당 품목기준코드는 1~20건까지 허용하며, {@code includeActiveMedications}를 생략하면
 * 프로필의 기존 활성 약물을 포함해 교차 점검한다.
 */
public record MedicationDurCheckRequest(
		@NotEmpty(message = "사전 점검할 품목기준코드 목록은 필수입니다.")
		@Size(min = 1, max = 20, message = "사전 점검 의약품은 1건 이상 20건 이하여야 합니다.")
		List<@NotBlank(message = "품목기준코드는 공백일 수 없습니다.") String> itemSeqs,

		Boolean includeActiveMedications
) {

	/**
	 * {@code includeActiveMedications}가 미전달 또는 {@code null}인 경우 기본값 {@code true}로 해석한다.
	 */
	public boolean resolveIncludeActiveMedications() {
		return !Boolean.FALSE.equals(includeActiveMedications);
	}
}
