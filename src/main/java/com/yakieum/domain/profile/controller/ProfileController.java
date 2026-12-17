package com.yakieum.domain.profile.controller;

import com.yakieum.domain.profile.dto.ProfileCreateRequest;
import com.yakieum.domain.profile.dto.ProfileDetailResponse;
import com.yakieum.domain.profile.dto.ProfileSummaryResponse;
import com.yakieum.domain.profile.dto.ProfileUpdateRequest;
import com.yakieum.domain.profile.service.ProfileImageService;
import com.yakieum.domain.profile.service.ProfileService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 다중 복용 대상자 프로필(Profile) CRUD, 생활 시간대 슬롯 설정 및 프로필 아바타 이미지 관리를 처리하는 컨트롤러이다 (API_SPEC.md 5.1~5.3, 5.7절).
 */
@RestController
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
public class ProfileController {

	private final ProfileService profileService;
	private final ProfileImageService profileImageService;

	/**
	 * 복용 대상자 프로필을 생성하고 201 Created로 응답한다 (POST /api/v1/profiles).
	 */
	@PostMapping
	public ResponseEntity<ApiResponse<ProfileDetailResponse>> createProfile(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@Valid @RequestBody ProfileCreateRequest request
	) {
		ProfileDetailResponse response = profileService.createProfile(principal.userId(), request);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok("프로필이 생성되었습니다.", response));
	}

	/**
	 * 내 소유 프로필과 공유 수락(ACCEPTED)한 프로필 목록을 통합 조회한다 (GET /api/v1/profiles).
	 */
	@GetMapping
	public ResponseEntity<ApiResponse<List<ProfileSummaryResponse>>> getProfiles(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		List<ProfileSummaryResponse> responses = profileService.getAccessibleProfiles(principal.userId());
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", responses));
	}

	/**
	 * 특정 프로필의 상세 정보와 생활 슬롯 기준 시각을 조회한다 (GET /api/v1/profiles/{profileId}).
	 */
	@GetMapping("/{profileId}")
	public ResponseEntity<ApiResponse<ProfileDetailResponse>> getProfileDetail(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId
	) {
		ProfileDetailResponse response = profileService.getProfileDetail(principal.userId(), profileId);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}

	/**
	 * 프로필 기본 정보, 생활 슬롯 시각, 미복용 기준 시간을 부분 수정한다 (PATCH /api/v1/profiles/{profileId}).
	 */
	@PatchMapping("/{profileId}")
	public ResponseEntity<ApiResponse<ProfileDetailResponse>> updateProfile(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@Valid @RequestBody ProfileUpdateRequest request
	) {
		ProfileDetailResponse response = profileService.updateProfile(
				principal.userId(),
				profileId,
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("프로필이 수정되었습니다.", response));
	}

	/**
	 * 소유자(OWNER) 권한으로 프로필과 연관 데이터를 삭제한다 (DELETE /api/v1/profiles/{profileId}).
	 */
	@DeleteMapping("/{profileId}")
	public ResponseEntity<ApiResponse<Void>> deleteProfile(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId
	) {
		profileService.deleteProfile(principal.userId(), profileId);
		return ResponseEntity.ok(ApiResponse.ok("프로필이 삭제되었습니다.", null));
	}

	/**
	 * 프로필 아바타 이미지를 업로드하거나 기존 이미지를 교체한다 (POST /api/v1/profiles/{profileId}/image).
	 * {@code file} 파트가 누락된 경우에도 서비스 검증을 거쳐 {@code PROFILE_IMAGE_INVALID} 에러 코드로 일관 응답한다.
	 */
	@PostMapping(value = "/{profileId}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<ApiResponse<ProfileDetailResponse>> uploadProfileImage(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestPart(value = "file", required = false) MultipartFile file
	) {
		ProfileDetailResponse response = profileImageService.uploadProfileImage(
				principal.userId(),
				profileId,
				file
		);
		return ResponseEntity.ok(ApiResponse.ok("프로필 이미지가 업로드되었습니다.", response));
	}

	/**
	 * 프로필 아바타 이미지를 삭제하여 기본 아바타 상태로 복원한다 (DELETE /api/v1/profiles/{profileId}/image).
	 */
	@DeleteMapping("/{profileId}/image")
	public ResponseEntity<ApiResponse<ProfileDetailResponse>> deleteProfileImage(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId
	) {
		ProfileDetailResponse response = profileImageService.deleteProfileImage(
				principal.userId(),
				profileId
		);
		return ResponseEntity.ok(ApiResponse.ok("프로필 이미지가 삭제되었습니다.", response));
	}
}
