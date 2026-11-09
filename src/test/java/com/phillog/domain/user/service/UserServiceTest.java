package com.phillog.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.phillog.domain.user.dto.UserMeResponse;
import com.phillog.domain.user.dto.UserUpdateRequest;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * UserService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

	@Mock
	private UserRepository userRepository;

	private UserService userService;

	@BeforeEach
	void setUp() {
		this.userService = new UserService(userRepository);
	}

	@Test
	@DisplayName("내 계정 정보 조회 시 User 엔티티 정보를 UserMeResponse로 변환하여 반환한다")
	void getMeSuccess() {
		User user = User.builder()
				.email("user@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));

		UserMeResponse response = userService.getMe(1L);

		assertThat(response.userId()).isEqualTo(1L);
		assertThat(response.email()).isEqualTo("user@phillog.com");
		assertThat(response.name()).isEqualTo("홍길동");
		assertThat(response.authProvider()).isEqualTo(AuthProvider.LOCAL);
		assertThat(response.pushEnabled()).isTrue();
		assertThat(response.timezone()).isEqualTo("Asia/Seoul");
	}

	@Test
	@DisplayName("내 계정 정보 부분 수정 요청 시 지정한 필드만 업데이트하여 반환한다")
	void updateMeSuccess() {
		User user = User.builder()
				.email("user@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));

		UserMeResponse updated = userService.updateMe(
				1L,
				new UserUpdateRequest("홍길동(보호자)", false, "Asia/Tokyo")
		);

		assertThat(updated.name()).isEqualTo("홍길동(보호자)");
		assertThat(updated.pushEnabled()).isFalse();
		assertThat(updated.timezone()).isEqualTo("Asia/Tokyo");
	}

	@Test
	@DisplayName("존재하지 않는 회원 ID 조회 시 USER_NOT_FOUND(404) 예외가 발생한다")
	void getMeWhenUserNotFoundThrowsException() {
		when(userRepository.findById(999L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> userService.getMe(999L))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.USER_NOT_FOUND);
	}
}
