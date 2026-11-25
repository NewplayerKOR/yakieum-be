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

import com.yakieum.domain.profile.dto.ProfileCreateRequest;
import com.yakieum.domain.profile.dto.ProfileDetailResponse;
import com.yakieum.domain.profile.dto.ProfileSummaryResponse;
import com.yakieum.domain.profile.dto.ProfileUpdateRequest;
import com.yakieum.domain.profile.entity.AgeGroupWarningTarget;
import com.yakieum.domain.profile.entity.Gender;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.service.ProfileService;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.error.GlobalExceptionHandler;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtTokenProvider;
import java.time.LocalDate;
import java.time.LocalTime;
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
 * ProfileController 및 Spring Security JWT 인증 연동 웹 슬라이스 테스트.
 */
@WebMvcTest(controllers = ProfileController.class)
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class ProfileControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private ProfileService profileService;

	@Test
	@DisplayName("POST /api/v1/profiles 호출 시 201 Created와 HH:mm:ss 형식의 슬롯 시각을 포함한 프로필 정보를 반환한다")
	void createProfileReturns201() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		ProfileDetailResponse detailResponse = new ProfileDetailResponse(
				12L,
				1L,
				"어머니",
				RelationshipType.PARENT,
				LocalDate.of(1952, 3, 10),
				74,
				AgeGroupWarningTarget.SENIOR,
				Gender.FEMALE,
				false,
				"페니실린 계열 항생제 발진 이력",
				LocalTime.of(7, 30),
				LocalTime.of(12, 0),
				LocalTime.of(18, 0),
				LocalTime.of(21, 30),
				120,
				ProfileRole.OWNER
		);

		when(profileService.createProfile(eq(1L), any(ProfileCreateRequest.class)))
				.thenReturn(detailResponse);

		String requestJson = """
				{
				  "name": "어머니",
				  "relationship": "PARENT",
				  "birthDate": "1952-03-10",
				  "gender": "FEMALE",
				  "allergyMemo": "페니실린 계열 항생제 발진 이력",
				  "morningSlotTime": "07:30",
				  "lunchSlotTime": "12:00",
				  "dinnerSlotTime": "18:00",
				  "bedtimeSlotTime": "21:30",
				  "missedThresholdMinutes": 120
				}
				""";

		mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestJson))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.message").value("프로필이 생성되었습니다."))
				.andExpect(jsonPath("$.data.profileId").value(12))
				.andExpect(jsonPath("$.data.pregnantOrNursing").value(false))
				.andExpect(jsonPath("$.data.ageGroupWarningTarget").value("SENIOR"))
				.andExpect(jsonPath("$.data.morningSlotTime").value("07:30:00"))
				.andExpect(jsonPath("$.data.bedtimeSlotTime").value("21:30:00"))
				.andExpect(jsonPath("$.data.myRole").value("OWNER"));
	}

	@Test
	@DisplayName("GET /api/v1/profiles 호출 시 소유 및 공유 프로필 요약 목록을 반환한다")
	void getProfilesReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		List<ProfileSummaryResponse> summaries = List.of(
				new ProfileSummaryResponse(
						10L,
						"홍길동",
						RelationshipType.SELF,
						LocalDate.of(1990, 5, 15),
						AgeGroupWarningTarget.ADULT,
						false,
						ProfileRole.OWNER,
						false,
						null,
						2L
				),
				new ProfileSummaryResponse(
						12L,
						"어머니",
						RelationshipType.PARENT,
						LocalDate.of(1952, 3, 10),
						AgeGroupWarningTarget.SENIOR,
						false,
						ProfileRole.CAREGIVER_EDITOR,
						true,
						"홍길동",
						4L
				)
		);

		when(profileService.getAccessibleProfiles(1L)).thenReturn(summaries);

		mockMvc.perform(get("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data").isArray())
				.andExpect(jsonPath("$.data[0].profileId").value(10))
				.andExpect(jsonPath("$.data[0].ownerName").doesNotExist())
				.andExpect(jsonPath("$.data[1].profileId").value(12))
				.andExpect(jsonPath("$.data[1].ownerName").value("홍길동"))
				.andExpect(jsonPath("$.data[1].myRole").value("CAREGIVER_EDITOR"));
	}

	@Test
	@DisplayName("GET /api/v1/profiles/{profileId} 호출 시 프로필 상세 정보를 반환한다")
	void getProfileDetailReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		ProfileDetailResponse detailResponse = new ProfileDetailResponse(
				10L,
				1L,
				"홍길동",
				RelationshipType.SELF,
				LocalDate.of(1990, 5, 15),
				36,
				AgeGroupWarningTarget.ADULT,
				Gender.MALE,
				false,
				null,
				LocalTime.of(8, 0),
				LocalTime.of(12, 30),
				LocalTime.of(18, 30),
				LocalTime.of(22, 30),
				120,
				ProfileRole.OWNER
		);

		when(profileService.getProfileDetail(1L, 10L)).thenReturn(detailResponse);

		mockMvc.perform(get("/api/v1/profiles/10")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.profileId").value(10))
				.andExpect(jsonPath("$.data.morningSlotTime").value("08:00:00"));
	}

	@Test
	@DisplayName("PATCH /api/v1/profiles/{profileId} 호출 시 수정된 프로필 상세 정보를 반환한다")
	void updateProfileReturns200() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");
		ProfileDetailResponse updatedResponse = new ProfileDetailResponse(
				12L,
				1L,
				"어머니",
				RelationshipType.PARENT,
				LocalDate.of(1952, 3, 10),
				74,
				AgeGroupWarningTarget.SENIOR,
				Gender.FEMALE,
				false,
				"고혈압 기저질환",
				LocalTime.of(7, 0),
				LocalTime.of(12, 0),
				LocalTime.of(18, 0),
				LocalTime.of(21, 0),
				90,
				ProfileRole.OWNER
		);

		when(profileService.updateProfile(eq(1L), eq(12L), any(ProfileUpdateRequest.class)))
				.thenReturn(updatedResponse);

		String requestJson = """
				{
				  "morningSlotTime": "07:00",
				  "missedThresholdMinutes": 90
				}
				""";

		mockMvc.perform(patch("/api/v1/profiles/12")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestJson))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("프로필이 수정되었습니다."))
				.andExpect(jsonPath("$.data.morningSlotTime").value("07:00:00"))
				.andExpect(jsonPath("$.data.missedThresholdMinutes").value(90));
	}

	@Test
	@DisplayName("DELETE /api/v1/profiles/{profileId} 호출 시 200 OK를 반환하고, 기본 본인(SELF) 삭제 시 400 에러를 반환한다")
	void deleteProfileSuccessAndSelfForbidden() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");

		doNothing().when(profileService).deleteProfile(1L, 12L);
		doThrow(new BusinessException(ErrorCode.PROFILE_SELF_DELETE_FORBIDDEN))
				.when(profileService).deleteProfile(1L, 10L);

		mockMvc.perform(delete("/api/v1/profiles/12")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("프로필이 삭제되었습니다."));

		mockMvc.perform(delete("/api/v1/profiles/10")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("PROFILE_SELF_DELETE_FORBIDDEN"));
	}
}
