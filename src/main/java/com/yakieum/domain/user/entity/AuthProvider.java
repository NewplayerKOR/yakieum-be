package com.yakieum.domain.user.entity;

/**
 * 회원 가입 경로(인증 제공자)를 구분한다.
 * {@code LOCAL}은 이메일·비밀번호 기반 계정을 의미하며, {@code KAKAO}·{@code GOOGLE}은
 * 외부 OAuth2 소셜 로그인 계정으로 비밀번호 변경 및 비밀번호 기반 탈퇴 검증에서 제외한다.
 */
public enum AuthProvider {
	LOCAL,
	KAKAO,
	GOOGLE
}
