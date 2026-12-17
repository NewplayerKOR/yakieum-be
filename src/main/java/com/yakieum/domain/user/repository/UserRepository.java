package com.yakieum.domain.user.repository;

import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 회원 계정({@link User}) 엔티티의 JPA 데이터 접근을 담당한다.
 */
public interface UserRepository extends JpaRepository<User, Long> {

	/**
	 * 정규화된 이메일(공백 제거·소문자 변환)과 일치하는 회원을 조회한다.
	 */
	Optional<User> findByEmail(String email);

	/**
	 * 정규화된 이메일로 이미 가입된 계정이 존재하는지 확인한다.
	 */
	boolean existsByEmail(String email);

	/**
	 * 소셜 로그인 공급자와 공급자 고유 식별자 조합으로 기존 계정을 조회한다.
	 */
	Optional<User> findByAuthProviderAndProviderId(AuthProvider authProvider, String providerId);
}
