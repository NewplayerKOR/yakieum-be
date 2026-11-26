package com.yakieum.domain.profile.service;

import com.yakieum.domain.profile.dto.ProfileDetailResponse;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.profile.service.ProfileImageProcessor.ProcessedProfileImage;
import com.yakieum.global.storage.ObjectStorageClient;
import com.yakieum.global.storage.StorageObjectDeleteEvent;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * 프로필 아바타 이미지 업로드·교체·삭제 및 R2 고아 객체 방지(AFTER_COMMIT 정리 + DB 롤백 보상 삭제) 서비스 (SRS.md 5.19절, API_SPEC.md 5.7절).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileImageService {

	private final ProfileAccessValidator profileAccessValidator;
	private final ProfileImageProcessor profileImageProcessor;
	private final ObjectStorageClient objectStorageClient;
	private final ProfileRepository profileRepository;
	private final TransactionTemplate transactionTemplate;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 프로필 아바타 이미지를 검증·축소(EXIF 제거) 후 Cloudflare R2에 업로드하고 프로필을 갱신한다.
	 * 외부 R2 업로드 구간에는 DB 쓰기 트랜잭션을 점유하지 않으며, DB 갱신 실패·롤백 시 신규 업로드 객체를 즉시 보상 삭제하고
	 * 커밋 성공 시에만 기존 R2 객체를 AFTER_COMMIT 이벤트로 안전 삭제한다.
	 */
	public ProfileDetailResponse uploadProfileImage(Long userId, Long profileId, MultipartFile file) {
		ProfileAccessContext initialAccess = profileAccessValidator.validateEditorOrAbove(profileId, userId);
		ProfileRole myRole = initialAccess.myRole();

		ProcessedProfileImage processed = profileImageProcessor.process(file);
		String newObjectKey = buildObjectKey(profileId, processed.extension());
		String newPublicUrl = objectStorageClient.upload(
				newObjectKey,
				processed.bytes(),
				processed.contentType()
		);

		AtomicBoolean compensated = new AtomicBoolean(false);
		try {
			return transactionTemplate.execute(status -> {
				registerRollbackCompensation(newObjectKey, compensated);

				Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
				String previousObjectKey = profile.getProfileImageKey();
				profile.updateProfileImage(newObjectKey, newPublicUrl);
				profileRepository.saveAndFlush(profile);

				if (previousObjectKey != null && !previousObjectKey.isBlank()) {
					applicationEventPublisher.publishEvent(
							StorageObjectDeleteEvent.ofSingle(previousObjectKey)
					);
				}
				return ProfileDetailResponse.of(profile, myRole, LocalDate.now());
			});
		} catch (RuntimeException ex) {
			compensateDeleteOnce(newObjectKey, compensated);
			throw ex;
		}
	}

	/**
	 * 프로필 아바타 이미지를 삭제하여 기본 아바타 상태로 복원한다(이미 이미지가 없어도 멱등하게 200 OK 반환).
	 */
	@Transactional
	public ProfileDetailResponse deleteProfileImage(Long userId, Long profileId) {
		ProfileAccessContext context = profileAccessValidator.validateEditorOrAbove(profileId, userId);
		Profile profile = context.profile();
		String existingObjectKey = profile.getProfileImageKey();

		if (existingObjectKey != null && !existingObjectKey.isBlank()) {
			profile.clearProfileImage();
			applicationEventPublisher.publishEvent(StorageObjectDeleteEvent.ofSingle(existingObjectKey));
		} else if (profile.getProfileImageUrl() != null) {
			profile.clearProfileImage();
		}

		return ProfileDetailResponse.of(profile, context.myRole(), LocalDate.now());
	}

	private String buildObjectKey(Long profileId, String extension) {
		String compactUuid = UUID.randomUUID().toString().replace("-", "");
		return "profiles/" + profileId + "/" + compactUuid + "." + extension;
	}

	private void registerRollbackCompensation(String newObjectKey, AtomicBoolean compensated) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				if (status != STATUS_COMMITTED) {
					compensateDeleteOnce(newObjectKey, compensated);
				}
			}
		});
	}

	private void compensateDeleteOnce(String objectKey, AtomicBoolean compensated) {
		if (compensated.compareAndSet(false, true)) {
			log.warn("DB 트랜잭션 롤백이 감지되어 신규 업로드 R2 객체를 보상 삭제합니다. key={}", objectKey);
			objectStorageClient.delete(objectKey);
		}
	}
}
