package com.yakieum.domain.profile.controller;

import com.yakieum.domain.profile.dto.ProfileShareAcceptRequest;
import com.yakieum.domain.profile.dto.ProfileShareAcceptResponse;
import com.yakieum.domain.profile.dto.ProfileShareInviteRequest;
import com.yakieum.domain.profile.dto.ProfileShareInviteResponse;
import com.yakieum.domain.profile.dto.ProfileShareResponse;
import com.yakieum.domain.profile.dto.ProfileShareUpdateRequest;
import com.yakieum.domain.profile.service.ProfileShareService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 보호자 간 프로필 공유(ProfileShare) 초대 코드 발급·수락 및 권한·알림 관리를 처리하는 컨트롤러이다 (API_SPEC.md 5.4~5.6절).
 */
@RestController
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
public class ProfileShareController {

	private final ProfileShareService profileShareService;

	/**
	 * 보호자 공유 초대 코드를 발급하고 201 Created로 응답한다 (POST /api/v1/profiles/{profileId}/shares/invite).
	 * 요청 본문을 생략하면 서비스 기본값(CAREGIVER_EDITOR, 미복용 알림 수신 활성, 유효 시간 24시간)을 적용한다.
	 */
	@PostMapping("/{profileId}/shares/invite")
	public ResponseEntity<ApiResponse<ProfileShareInviteResponse>> createInvite(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@Valid @RequestBody(required = false) ProfileShareInviteRequest request
	) {
		ProfileShareInviteResponse response = profileShareService.createInvite(
				principal.userId(),
				profileId,
				request
		);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok("초대 코드가 발급되었습니다.", response));
	}

	/**
	 * 초대 코드를 검증해 프로필 공유를 수락한다 (POST /api/v1/profiles/shares/accept).
	 */
	@PostMapping("/shares/accept")
	public ResponseEntity<ApiResponse<ProfileShareAcceptResponse>> acceptInvite(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@Valid @RequestBody ProfileShareAcceptRequest request
	) {
		ProfileShareAcceptResponse response = profileShareService.acceptInvite(
				principal.userId(),
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("프로필 공유 수락이 완료되었습니다.", response));
	}

	/**
	 * 프로필에 연결된 공유 보호자 및 유효 대기 초대 목록을 조회한다 (GET /api/v1/profiles/{profileId}/shares).
	 */
	@GetMapping("/{profileId}/shares")
	public ResponseEntity<ApiResponse<List<ProfileShareResponse>>> getProfileShares(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId
	) {
		List<ProfileShareResponse> responses = profileShareService.getProfileShares(
				principal.userId(),
				profileId
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", responses));
	}

	/**
	 * 공유 권한(CAREGIVER_EDITOR/VIEWER)과 미복용 알림 수신 여부를 수정한다 (PATCH /api/v1/profiles/{profileId}/shares/{shareId}).
	 */
	@PatchMapping("/{profileId}/shares/{shareId}")
	public ResponseEntity<ApiResponse<ProfileShareResponse>> updateProfileShare(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long shareId,
			@Valid @RequestBody ProfileShareUpdateRequest request
	) {
		ProfileShareResponse response = profileShareService.updateProfileShare(
				principal.userId(),
				profileId,
				shareId,
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("공유 설정이 수정되었습니다.", response));
	}

	/**
	 * 소유자의 공유 권한 회수 또는 공유받은 보호자 본인의 공유 탈퇴를 처리한다 (DELETE /api/v1/profiles/{profileId}/shares/{shareId}).
	 */
	@DeleteMapping("/{profileId}/shares/{shareId}")
	public ResponseEntity<ApiResponse<Void>> revokeOrLeaveShare(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long shareId
	) {
		profileShareService.revokeOrLeaveShare(principal.userId(), profileId, shareId);
		return ResponseEntity.ok(ApiResponse.ok("공유가 해제되었습니다.", null));
	}
}
