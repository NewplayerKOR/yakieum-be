package com.yakieum.domain.profile.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.profile.dto.ProfileDetailResponse;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.profile.service.ProfileImageProcessor.ProcessedProfileImage;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.global.storage.ObjectStorageClient;
import com.yakieum.global.storage.StorageObjectDeleteEvent;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ProfileImageService 단위 테스트 (DB 롤백 보상 삭제 단 1회 실행, setRollbackOnly 보상, 멱등 삭제 검증).
 */
@ExtendWith(MockitoExtension.class)
class ProfileImageServiceTest {

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@Mock
	private ProfileImageProcessor profileImageProcessor;

	@Mock
	private ObjectStorageClient objectStorageClient;

	@Mock
	private ProfileRepository profileRepository;

	@Mock
	private ApplicationEventPublisher applicationEventPublisher;

	private ProfileImageService profileImageService;

	@BeforeEach
	void setUp() {
		TransactionTemplate transactionTemplate = new TransactionTemplate(new StubPlatformTransactionManager());
		this.profileImageService = new ProfileImageService(
				profileAccessValidator,
				profileImageProcessor,
				objectStorageClient,
				profileRepository,
				transactionTemplate,
				applicationEventPublisher
		);
	}

	@Test
	@DisplayName("R2 업로드 성공 후 DB saveAndFlush에서 예외가 발생하면 신규 업로드 R2 객체를 정확히 1회 보상 삭제하고 기존 키는 보존한다")
	void uploadProfileImageCompensatesNewKeyExactlyOnceOnDbException() {
		Profile profile = createProfileWithImage(12L, 1L, "profiles/12/old.jpg", "https://media.ttagyulab.com/profiles/12/old.jpg");
		MockMultipartFile file = new MockMultipartFile("file", "new.jpg", MediaType.IMAGE_JPEG_VALUE, new byte[]{1, 2, 3});

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(profileImageProcessor.process(file))
				.thenReturn(new ProcessedProfileImage(new byte[]{4, 5, 6}, "image/jpeg", "jpg"));
		when(objectStorageClient.upload(anyString(), any(byte[].class), eq("image/jpeg")))
				.thenAnswer(inv -> "https://media.ttagyulab.com/" + inv.getArgument(0, String.class));
		when(profileRepository.saveAndFlush(profile))
				.thenThrow(new DataIntegrityViolationException("simulated db error"));

		assertThatThrownBy(() -> profileImageService.uploadProfileImage(1L, 12L, file))
				.isInstanceOf(DataIntegrityViolationException.class);

		ArgumentCaptor<String> uploadedKeyCaptor = ArgumentCaptor.forClass(String.class);
		verify(objectStorageClient).upload(uploadedKeyCaptor.capture(), any(byte[].class), eq("image/jpeg"));
		String newObjectKey = uploadedKeyCaptor.getValue();

		// 신규 업로드 키는 정확히 1회 보상 삭제되고, 기존 키 삭제 이벤트는 발행되지 않는다
		verify(objectStorageClient, times(1)).delete(newObjectKey);
		verify(objectStorageClient, never()).delete("profiles/12/old.jpg");
		verify(applicationEventPublisher, never()).publishEvent(any(StorageObjectDeleteEvent.class));
	}

	@Test
	@DisplayName("트랜잭션이 커밋 단계에서 롤백(STATUS_ROLLED_BACK)될 때도 TransactionSynchronization을 통해 신규 키를 1회 보상 삭제한다")
	void uploadProfileImageCompensatesOnRollbackOnlyCompletion() {
		TransactionTemplate rollbackOnlyTemplate = new TransactionTemplate(new RollbackOnCommitTransactionManager());
		ProfileImageService serviceWithRollbackCommit = new ProfileImageService(
				profileAccessValidator,
				profileImageProcessor,
				objectStorageClient,
				profileRepository,
				rollbackOnlyTemplate,
				applicationEventPublisher
		);

		Profile profile = createProfileWithImage(12L, 1L, null, null);
		MockMultipartFile file = new MockMultipartFile("file", "new.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1, 2, 3});

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(profileImageProcessor.process(file))
				.thenReturn(new ProcessedProfileImage(new byte[]{4, 5, 6}, "image/png", "png"));
		when(objectStorageClient.upload(anyString(), any(byte[].class), eq("image/png")))
				.thenAnswer(inv -> "https://media.ttagyulab.com/" + inv.getArgument(0, String.class));
		when(profileRepository.saveAndFlush(profile)).thenReturn(profile);

		assertThatThrownBy(() -> serviceWithRollbackCommit.uploadProfileImage(1L, 12L, file))
				.isInstanceOf(IllegalStateException.class);

		ArgumentCaptor<String> uploadedKeyCaptor = ArgumentCaptor.forClass(String.class);
		verify(objectStorageClient).upload(uploadedKeyCaptor.capture(), any(byte[].class), eq("image/png"));
		verify(objectStorageClient, times(1)).delete(uploadedKeyCaptor.getValue());
	}

	@Test
	@DisplayName("프로필 이미지 삭제 시 기존 키가 있으면 삭제 이벤트를 발행하고, 없으면 멱등하게 null URL을 반환한다")
	void deleteProfileImagePublishesDeleteEventOrActsIdempotently() {
		Profile profile = createProfileWithImage(
				12L,
				1L,
				"profiles/12/existing.jpg",
				"https://media.ttagyulab.com/profiles/12/existing.jpg"
		);
		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.CAREGIVER_EDITOR));

		ProfileDetailResponse firstDelete = profileImageService.deleteProfileImage(1L, 12L);
		assertThat(firstDelete.profileImageUrl()).isNull();
		assertThat(profile.getProfileImageKey()).isNull();
		verify(applicationEventPublisher, times(1))
				.publishEvent(new StorageObjectDeleteEvent(List.of("profiles/12/existing.jpg")));

		ProfileDetailResponse secondDelete = profileImageService.deleteProfileImage(1L, 12L);
		assertThat(secondDelete.profileImageUrl()).isNull();
		verify(applicationEventPublisher, times(1)).publishEvent(any(StorageObjectDeleteEvent.class));
	}

	private Profile createProfileWithImage(Long profileId, Long userId, String key, String url) {
		User user = User.builder()
				.email("owner@yakieum.com")
				.name("소유자")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", userId);

		Profile profile = Profile.builder()
				.ownerUser(user)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.build();
		ReflectionTestUtils.setField(profile, "id", profileId);
		if (key != null || url != null) {
			profile.updateProfileImage(key, url);
		}
		return profile;
	}

	private static final class StubPlatformTransactionManager extends AbstractPlatformTransactionManager {

		@Override
		protected Object doGetTransaction() {
			return new Object();
		}

		@Override
		protected void doBegin(Object transaction, TransactionDefinition definition) {
			// in-memory stub transaction
		}

		@Override
		protected void doCommit(DefaultTransactionStatus status) {
			// in-memory stub commit
		}

		@Override
		protected void doRollback(DefaultTransactionStatus status) {
			// in-memory stub rollback
		}
	}

	private static final class RollbackOnCommitTransactionManager extends AbstractPlatformTransactionManager {

		@Override
		protected Object doGetTransaction() {
			return new Object();
		}

		@Override
		protected void doBegin(Object transaction, TransactionDefinition definition) {
			// in-memory stub transaction
		}

		@Override
		protected void doCommit(DefaultTransactionStatus status) {
			throw new IllegalStateException("commit failed");
		}

		@Override
		protected void doRollback(DefaultTransactionStatus status) {
			// in-memory stub rollback
		}
	}
}
