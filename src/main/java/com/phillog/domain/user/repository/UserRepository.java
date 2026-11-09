package com.phillog.domain.user.repository;

import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 회원 계정(User) 데이터 접근 Repository.
 */
public interface UserRepository extends JpaRepository<User, Long> {

	Optional<User> findByEmail(String email);

	boolean existsByEmail(String email);

	Optional<User> findByAuthProviderAndProviderId(AuthProvider authProvider, String providerId);
}
