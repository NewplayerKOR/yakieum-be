package com.yakieum.domain.medication.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 다건 약물 등록 전 일괄 DUR 사전 안전 점검 요청 DTO (API_SPEC.md 7.3절).
 */
public record MedicationDurCheckRequest(
		@NotEmpty(message = "사전 점검할 품목기준코드 목록은 필수입니다.")
		@Size(min = 1, max = 20, message = "사전 점검 의약품은 1건 이상 20건 이하여야 합니다.")
		List<@NotBlank(message = "품목기준코드는 공백일 수 없습니다.") String> itemSeqs,

		Boolean includeActiveMedications
) {

	/**
	 * 미전달 또는 null인 경우 기본값 true로 해석한다.
	 */
	public boolean resolveIncludeActiveMedications() {
		return !Boolean.FALSE.equals(includeActiveMedications);
	}
}
