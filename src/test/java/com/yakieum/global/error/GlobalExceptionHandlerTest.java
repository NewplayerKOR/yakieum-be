package com.yakieum.global.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.global.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * GlobalExceptionHandler 및 ErrorCode 단위 테스트.
 */
class GlobalExceptionHandlerTest {

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.standaloneSetup(new TestExceptionController())
				.setControllerAdvice(new GlobalExceptionHandler())
				.build();
	}

	@Test
	@DisplayName("ErrorCode 카탈로그에 API_SPEC.md 기준 39개 표준 에러 코드가 모두 정의되어 있다")
	void errorCodeCatalogContainsAll39Codes() {
		assertThat(ErrorCode.values()).hasSize(39);
		assertThat(ErrorCode.PROFILE_IMAGE_INVALID.getCode()).isEqualTo("PROFILE_IMAGE_INVALID");
		assertThat(ErrorCode.STORAGE_UPLOAD_FAILED.getCode()).isEqualTo("STORAGE_UPLOAD_FAILED");
		assertThat(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID.getCode()).isEqualTo("AUTH_EMAIL_VERIFICATION_INVALID");
		assertThat(ErrorCode.AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED.getCode())
				.isEqualTo("AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED");
		assertThat(ErrorCode.AUTH_EMAIL_VERIFICATION_COOLDOWN.getCode())
				.isEqualTo("AUTH_EMAIL_VERIFICATION_COOLDOWN");
		assertThat(ErrorCode.AUTH_EMAIL_SEND_FAILED.getCode()).isEqualTo("AUTH_EMAIL_SEND_FAILED");
	}

	@Test
	@DisplayName("BusinessException 발생 시 지정된 ErrorCode의 HTTP 상태와 에러 응답을 반환한다")
	void handleBusinessException() throws Exception {
		mockMvc.perform(get("/test/business-error"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_NOT_FOUND.getCode()))
				.andExpect(jsonPath("$.message").value(ErrorCode.PROFILE_NOT_FOUND.getMessage()))
				.andExpect(jsonPath("$.timestamp").exists());
	}

	@Test
	@DisplayName("@Valid 입력값 검증 실패 시 400 Bad Request와 필드별 상세 오류 목록을 반환한다")
	void handleValidationException() throws Exception {
		String invalidJson = """
				{
				  "name": "",
				  "dosageAmount": -1
				}
				""";

		mockMvc.perform(post("/test/validation")
						.contentType(MediaType.APPLICATION_JSON)
						.content(invalidJson))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()))
				.andExpect(jsonPath("$.errors").isArray())
				.andExpect(jsonPath("$.errors.length()").value(2));
	}

	@Test
	@DisplayName("지원하지 않는 HTTP Method 호출 시 405 Method Not Allowed를 반환한다")
	void handleMethodNotAllowed() throws Exception {
		mockMvc.perform(post("/test/business-error"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_METHOD_NOT_ALLOWED.getCode()));
	}

	@Test
	@DisplayName("업로드 파일 크기 초과 시 경로에 따라 OCR_INVALID_IMAGE 또는 PROFILE_IMAGE_INVALID 코드를 반환한다")
	void handleMaxUploadSizeExceeded() throws Exception {
		mockMvc.perform(get("/test/upload-limit"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.OCR_INVALID_IMAGE.getCode()))
				.andExpect(jsonPath("$.message").value(ErrorCode.OCR_INVALID_IMAGE.getMessage()));

		mockMvc.perform(post("/api/v1/profiles/12/image"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_IMAGE_INVALID.getCode()))
				.andExpect(jsonPath("$.message").value(ErrorCode.PROFILE_IMAGE_INVALID.getMessage()));
	}

	@Test
	@DisplayName("예상하지 못한 런타임 예외 발생 시 500 Internal Server Error를 반환한다")
	void handleInternalError() throws Exception {
		mockMvc.perform(get("/test/runtime-error"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INTERNAL_ERROR.getCode()))
				.andExpect(jsonPath("$.message").value(ErrorCode.COMMON_INTERNAL_ERROR.getMessage()));
	}

	@RestController
	static class TestExceptionController {

		@GetMapping("/test/business-error")
		public ApiResponse<Void> throwBusinessError() {
			throw new BusinessException(ErrorCode.PROFILE_NOT_FOUND);
		}

		@PostMapping("/test/validation")
		public ApiResponse<Void> validateInput(@Valid @RequestBody SampleRequest request) {
			return ApiResponse.ok();
		}

		@GetMapping("/test/upload-limit")
		public ApiResponse<Void> throwUploadLimitError() {
			throw new MaxUploadSizeExceededException(10L * 1024L * 1024L);
		}

		@PostMapping("/api/v1/profiles/{profileId}/image")
		public ApiResponse<Void> throwProfileImageUploadLimitError() {
			throw new MaxUploadSizeExceededException(5L * 1024L * 1024L);
		}

		@GetMapping("/test/runtime-error")
		public ApiResponse<Void> throwRuntimeError() {
			throw new IllegalStateException("Unexpected failure");
		}
	}

	record SampleRequest(
			@NotBlank(message = "약물명은 필수입니다.") String name,
			@Positive(message = "1회 복용량은 0보다 커야 합니다.") int dosageAmount
	) {
	}
}
