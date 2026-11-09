package com.phillog.domain.user.dto;

import com.phillog.domain.profile.entity.Gender;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * 이메일 회원가입 요청 DTO (API_SPEC.md 4.1절).
 */
public record SignupRequest(
		@NotBlank(message = "이메일은 필수입니다.")
		@Email(message = "올바른 이메일 형식이 아닙니다.")
		@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
		String email,

		@NotBlank(message = "비밀번호는 필수입니다.")
		@Size(min = 8, max = 64, message = "비밀번호는 8자 이상 64자 이하여야 합니다.")
		String password,

		@NotBlank(message = "이름은 필수입니다.")
		@Size(min = 1, max = 100, message = "이름은 1자 이상 100자 이하여야 합니다.")
		String name,

		LocalDate birthDate,

		Gender gender
) {
}
