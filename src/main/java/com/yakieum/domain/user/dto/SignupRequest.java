package com.yakieum.domain.user.dto;

import com.yakieum.domain.profile.entity.Gender;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * 이메일 회원가입({@code POST /api/v1/auth/signup}) 요청 본문을 전달한다 (API_SPEC.md 4.1절).
 *
 * <p>신규 {@code LOCAL} 회원 생성과 함께 기본 본인({@code SELF}) 프로필을 자동 생성하는 입력으로 사용한다.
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

		// 선택 입력이며, null을 허용하고 가입 시 자동 생성하는 기본 본인(SELF) 프로필에 저장한다.
		LocalDate birthDate,

		// 선택 입력이며, null을 허용하고 가입 시 자동 생성하는 기본 본인(SELF) 프로필에 저장한다.
		Gender gender,

		// 이메일 선인증 정책(required=true) 활성 시 필수이며, 비활성 시에도 값을 전달하면 email 일치 검증 후 1회 소비한다.
		@Size(max = 128, message = "이메일 인증 토큰 형식이 올바르지 않습니다.")
		String emailVerificationToken
) {
}
