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
 * 프로필 아바타 이미지의 업로드·교체·삭제를 처리하며 R2와 DB 간 정합성 및 커넥션 풀을 보호하는 서비스이다 (SRS.md 5.19절, API_SPEC.md 5.7절).
 *
 * <p>외부 네트워크 I/O(R2 업로드) 구간에서는 DB 트랜잭션을 열지 않아 소형 커넥션 풀 점유를 방지한다.
 * DB 반영 실패·롤백 시에는 새로 업로드한 R2 객체를 즉시 보상 삭제해 고아 객체를 막고,
 * 기존 아바타 이미지의 교체·삭제는 DB 커밋 성공 시에만 {@code AFTER_COMMIT} 이벤트({@link StorageObjectDeleteEvent})로 실행한다.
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
	 * 프로필 아바타 이미지를 검증·축소(EXIF 제거) 후 Cloudflare R2에 업로드하고 프로필을 갱신한다 (POST /api/v1/profiles/{profileId}/image).
	 *
	 * <p>외부 R2 업로드 구간에는 DB 쓰기 트랜잭션을 점유하지 않으며, DB 갱신 실패·롤백 시 신규 업로드 객체를 즉시 보상 삭제하고
	 * 커밋 성공 시에만 기존 R2 객체를 AFTER_COMMIT 이벤트로 안전하게 삭제한다.
	 *
	 * @param userId 업로드를 요청한 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param file 업로드할 프로필 이미지 멀티파트 파일
	 * @return 갱신된 프로필 상세 응답
	 * @throws BusinessException EDITOR 이상 권한이 없거나 이미지 검증·스토리지 업로드에 실패하면 예외를 발생시킨다.
	 */
	public ProfileDetailResponse uploadProfileImage(Long userId, Long profileId, MultipartFile file) {
		// 1단계: 불필요한 이미지 디코딩과 외부 R2 업로드를 막기 위해 트랜잭션 진입 전에 편집 권한을 선검증한다.
		ProfileAccessContext initialAccess = profileAccessValidator.validateEditorOrAbove(profileId, userId);
		ProfileRole myRole = initialAccess.myRole();

		// 2단계: 이미지 정규화와 외부 R2 업로드를 DB 트랜잭션 바깥에서 수행해 네트워크 지연 동안 DB 커넥션을 점유하지 않는다.
		ProcessedProfileImage processed = profileImageProcessor.process(file);
		String newObjectKey = buildObjectKey(profileId, processed.extension());
		String newPublicUrl = objectStorageClient.upload(
				newObjectKey,
				processed.bytes(),
				processed.contentType()
		);

		// 3단계: 짧은 DB 트랜잭션으로 프로필 메타데이터만 갱신하고, 롤백 보상 삭제와 커밋 후 구 객체 삭제를 분리 등록한다.
		AtomicBoolean compensated = new AtomicBoolean(false);
		try {
			return transactionTemplate.execute(status -> {
				registerRollbackCompensation(newObjectKey, compensated);

				// 외부 업로드 도중 권한이 회수되거나 프로필이 변경될 수 있으므로 트랜잭션 내에서 최신 상태를 재검증한다.
				Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
				String previousObjectKey = profile.getProfileImageKey();
				profile.updateProfileImage(newObjectKey, newPublicUrl);
				// DB 제약 위반 등 저장 예외를 트랜잭션 경계 안에서 즉시 감지하도록 플러시한다.
				profileRepository.saveAndFlush(profile);

				// 교체 전 기존 R2 객체는 DB 커밋 완료(AFTER_COMMIT) 이후에만 삭제해 롤백 시 기존 아바타 유실을 방지한다.
				if (previousObjectKey != null && !previousObjectKey.isBlank()) {
					applicationEventPublisher.publishEvent(
							StorageObjectDeleteEvent.ofSingle(previousObjectKey)
					);
				}
				return ProfileDetailResponse.of(profile, myRole, LocalDate.now());
			});
		} catch (RuntimeException ex) {
			// 트랜잭션 동기화 콜백이 실행되지 못한 예외 경로에서도 신규 R2 고아 객체를 남기지 않도록 보상 삭제를 보장한다.
			compensateDeleteOnce(newObjectKey, compensated);
			throw ex;
		}
	}

	/**
	 * 프로필 아바타 이미지를 삭제하여 기본 아바타 상태로 복원한다 (DELETE /api/v1/profiles/{profileId}/image).
	 *
	 * <p>이미 이미지가 없어도 예외를 발생시키지 않고 멱등하게 200 OK 응답을 반환하며,
	 * 기존 R2 오브젝트 삭제는 DB 커밋 성공 시점의 AFTER_COMMIT 이벤트로 위임한다.
	 *
	 * @param userId 삭제를 요청한 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @return 이미지가 초기화된 프로필 상세 응답
	 * @throws BusinessException 프로필이 없거나 EDITOR 이상 권한이 없으면 예외를 발생시킨다.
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
			// 오브젝트 키 없이 외부·잔존 URL만 남아 있는 비정상 상태도 함께 비워 기본 아바타로 복구한다.
			profile.clearProfileImage();
		}

		return ProfileDetailResponse.of(profile, context.myRole(), LocalDate.now());
	}

	// 매 업로드마다 고유 UUID 기반 키를 부여해 브라우저·CDN 캐시 충돌과 기존 파일 덮어쓰기를 방지한다.
	private String buildObjectKey(Long profileId, String extension) {
		String compactUuid = UUID.randomUUID().toString().replace("-", "");
		return "profiles/" + profileId + "/" + compactUuid + "." + extension;
	}

	// 트랜잭션이 커밋 외 상태(롤백·미확정)로 끝나면 afterCompletion 콜백에서 신규 R2 객체를 보상 삭제하도록 등록한다.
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

	// afterCompletion 콜백과 catch 블록 양쪽에서 호출될 수 있으므로 AtomicBoolean CAS로 중복 R2 삭제를 차단한다.
	private void compensateDeleteOnce(String objectKey, AtomicBoolean compensated) {
		if (compensated.compareAndSet(false, true)) {
			log.warn("DB 트랜잭션 롤백이 감지되어 신규 업로드 R2 객체를 보상 삭제합니다. key={}", objectKey);
			objectStorageClient.delete(objectKey);
		}
	}
}
