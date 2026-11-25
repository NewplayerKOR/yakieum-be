package com.yakieum.domain.profile.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.profile.dto.ProfileShareAcceptRequest;
import com.yakieum.domain.profile.dto.ProfileShareAcceptResponse;
import com.yakieum.domain.profile.dto.ProfileShareInviteRequest;
import com.yakieum.domain.profile.dto.ProfileShareInviteResponse;
import com.yakieum.domain.profile.dto.ProfileShareResponse;
import com.yakieum.domain.profile.dto.ProfileShareUpdateRequest;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.service.ProfileShareService;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.error.GlobalExceptionHandler;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtTokenProvider;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * ProfileShareController 웹 슬라이스 테스트.
 */
@WebMvcTest(controllers = ProfileShareController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class ProfileShareControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private ProfileShareService profileShareService;

	@Test
	@DisplayName("POST /api/v1/profiles/{profileId}/shares/invite 호출 시 201 Created와 초대 코드 정보를 반환한다")
	void createInviteReturns201() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "owner@yakieum.com");
		ProfileShareInviteResponse inviteResponse = new ProfileShareInviteResponse(
				50L,
				12L,
				"YI-9F8A-2C4B",
				ShareRole.CAREGIVER_EDITOR,
				true,
				OffsetDateTime.parse("2026-11-10T08:00:00+09:00"),
				ShareStatus.PENDING
		);

		when(profileShareService.createInvite(eq(1L), eq(12L), any(ProfileShareInviteRequest.class)))
				.thenReturn(inviteResponse);

		String requestJson = """
				{
				  "shareRole": "CAREGIVER_EDITOR",
				  "receiveMissedAlert": true,
				  "validHours": 24
				}
				""";

		mockMvc.perform(post("/api/v1/profiles/12/shares/invite")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestJson))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("초대 코드가 발급되었습니다."))
				.andExpect(jsonPath("$.data.shareId").value(50))
				.andExpect(jsonPath("$.data.inviteCode").value("YI-9F8A-2C4B"))
				.andExpect(jsonPath("$.data.status").value("PENDING"));
	}

	@Test
	@DisplayName("POST /api/v1/profiles/shares/accept 호출 시 200 OK와 수락된 프로필 공유 정보를 반환한다")
	void acceptInviteReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(2L, "caregiver@yakieum.com");
		ProfileShareAcceptResponse acceptResponse = new ProfileShareAcceptResponse(
				50L,
				12L,
				"어머니",
				"홍길동",
				ShareRole.CAREGIVER_EDITOR,
				true,
				ShareStatus.ACCEPTED
		);

		when(profileShareService.acceptInvite(eq(2L), any(ProfileShareAcceptRequest.class)))
				.thenReturn(acceptResponse);

		String requestJson = """
				{
				  "inviteCode": "YI-9F8A-2C4B"
				}
				""";

		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestJson))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("프로필 공유 수락이 완료되었습니다."))
				.andExpect(jsonPath("$.data.profileName").value("어머니"))
				.andExpect(jsonPath("$.data.ownerName").value("홍길동"))
				.andExpect(jsonPath("$.data.status").value("ACCEPTED"));
	}

	@Test
	@DisplayName("GET /api/v1/profiles/{profileId}/shares 호출 시 공유 보호자 목록을 반환한다")
	void getProfileSharesReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "owner@yakieum.com");
		List<ProfileShareResponse> responses = List.of(
				new ProfileShareResponse(
						50L,
						12L,
						2L,
						"김보호",
						"caregiver@yakieum.com",
						ShareRole.CAREGIVER_EDITOR,
						true,
						ShareStatus.ACCEPTED,
						null,
						null,
						OffsetDateTime.parse("2026-11-09T08:00:00+09:00")
				)
		);

		when(profileShareService.getProfileShares(1L, 12L)).thenReturn(responses);

		mockMvc.perform(get("/api/v1/profiles/12/shares")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data[0].shareId").value(50))
				.andExpect(jsonPath("$.data[0].sharedUserName").value("김보호"))
				.andExpect(jsonPath("$.data[0].shareRole").value("CAREGIVER_EDITOR"));
	}

	@Test
	@DisplayName("PATCH /api/v1/profiles/{profileId}/shares/{shareId} 호출 시 수정된 공유 설정을 반환하고 권한 위반 시 403을 반환한다")
	void updateProfileShareSuccessAndForbidden() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "owner@yakieum.com");
		ProfileShareResponse updatedResponse = new ProfileShareResponse(
				50L,
				12L,
				2L,
				"김보호",
				"caregiver@yakieum.com",
				ShareRole.VIEWER,
				false,
				ShareStatus.ACCEPTED,
				null,
				null,
				OffsetDateTime.parse("2026-11-09T08:00:00+09:00")
		);

		when(profileShareService.updateProfileShare(eq(1L), eq(12L), eq(50L), any(ProfileShareUpdateRequest.class)))
				.thenReturn(updatedResponse);

		String requestJson = """
				{
				  "shareRole": "VIEWER",
				  "receiveMissedAlert": false
				}
				""";

		mockMvc.perform(patch("/api/v1/profiles/12/shares/50")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestJson))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("공유 설정이 수정되었습니다."))
				.andExpect(jsonPath("$.data.shareRole").value("VIEWER"))
				.andExpect(jsonPath("$.data.receiveMissedAlert").value(false));

		String viewerToken = jwtTokenProvider.createAccessToken(2L, "viewer@yakieum.com");
		doThrow(new BusinessException(ErrorCode.PROFILE_OWNER_ONLY))
				.when(profileShareService)
				.updateProfileShare(eq(2L), eq(12L), eq(50L), any(ProfileShareUpdateRequest.class));

		mockMvc.perform(patch("/api/v1/profiles/12/shares/50")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestJson))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_OWNER_ONLY"));
	}

	@Test
	@DisplayName("DELETE /api/v1/profiles/{profileId}/shares/{shareId} 호출 시 200 OK를 반환한다")
	void revokeOrLeaveShareReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "owner@yakieum.com");
		doNothing().when(profileShareService).revokeOrLeaveShare(1L, 12L, 50L);

		mockMvc.perform(delete("/api/v1/profiles/12/shares/50")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("공유가 해제되었습니다."));
	}
}
