package com.yakieum.domain.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.storage.ObjectStorageClient;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * TASK-P18-DEV-02 통합 테스트:
 * 프로필 이미지 업로드·교체·삭제, DTO 3종(프로필 목록/상세/대시보드) 전파, 권한(EDITOR/VIEWER),
 * AFTER_COMMIT 기존/연쇄(프로필 삭제·회원탈퇴) R2 정리, Flyway V6 스크립트 검증.
 */
@SpringBootTest
@ActiveProfiles("test")
class ProfileImageIntegrationTest {

	private static final String PUBLIC_BASE_URL = "https://media.ttagyulab.com";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private ProfileRepository profileRepository;

	@Autowired
	private ProfileShareRepository profileShareRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private ObjectStorageClient objectStorageClient;

	private MockMvc mockMvc;
	private final Map<Long, String> refreshStore = new ConcurrentHashMap<>();
	private final List<String> uploadedKeys = new ArrayList<>();
	private final List<String> deletedKeys = new ArrayList<>();

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();

		notificationLogRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();

		refreshStore.clear();
		uploadedKeys.clear();
		deletedKeys.clear();

		reset(refreshTokenRepository, objectStorageClient);

		doAnswer(inv -> {
			refreshStore.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(refreshTokenRepository).save(anyLong(), anyString(), any());
		when(refreshTokenRepository.findByUserId(anyLong()))
				.thenAnswer(inv -> Optional.ofNullable(refreshStore.get(inv.getArgument(0))));
		doAnswer(inv -> {
			refreshStore.remove(inv.getArgument(0));
			return null;
		}).when(refreshTokenRepository).deleteByUserId(anyLong());

		when(objectStorageClient.upload(anyString(), any(byte[].class), anyString()))
				.thenAnswer(inv -> {
					String key = inv.getArgument(0, String.class);
					uploadedKeys.add(key);
					return PUBLIC_BASE_URL + "/" + key;
				});
		doAnswer(inv -> {
			deletedKeys.add(inv.getArgument(0, String.class));
			return null;
		}).when(objectStorageClient).delete(anyString());
	}

	@Test
	@DisplayName("프로필 이미지 업로드·교체·삭제 시 DTO 3종(목록·상세·대시보드)에 전파되고 기존 객체가 AFTER_COMMIT으로 삭제된다")
	void uploadReplaceDeletePropagatesToDtosAndDeletesOldKeyAfterCommit() throws Exception {
		String token = signupAndGetAccessToken("img-owner@yakieum.com", "Password123!", "이미지오너");
		long profileId = getFirstProfileId(token);

		// 초기 상태: 목록/상세/대시보드 모두 profileImageUrl == null
		mockMvc.perform(get("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].profileImageUrl").value((Object) null));

		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profiles[0].profileImageUrl").value((Object) null));

		// 1차 업로드
		MockMultipartFile firstJpeg = new MockMultipartFile(
				"file",
				"first.jpg",
				MediaType.IMAGE_JPEG_VALUE,
				createSampleJpegBytes(800, 600)
		);
		MvcResult firstUploadResult = mockMvc.perform(multipart("/api/v1/profiles/" + profileId + "/image")
						.file(firstJpeg)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("프로필 이미지가 업로드되었습니다."))
				.andReturn();

		String firstUrl = JsonPath.read(
				firstUploadResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
				"$.data.profileImageUrl"
		);
		assertThat(uploadedKeys).hasSize(1);
		String firstKey = uploadedKeys.get(0);
		assertThat(firstUrl).isEqualTo(PUBLIC_BASE_URL + "/" + firstKey);
		assertThat(deletedKeys).isEmpty();

		// DTO 3종(프로필 목록 / 상세 / 대시보드) 전파 검증
		mockMvc.perform(get("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].profileImageUrl").value(firstUrl));

		mockMvc.perform(get("/api/v1/profiles/" + profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profileImageUrl").value(firstUrl));

		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profiles[0].profileImageUrl").value(firstUrl));

		// 2차 교체 업로드 -> 커밋 후 1차 키 자동 삭제
		MockMultipartFile secondJpeg = new MockMultipartFile(
				"file",
				"second.jpg",
				MediaType.IMAGE_JPEG_VALUE,
				createSampleJpegBytes(300, 300)
		);
		MvcResult secondUploadResult = mockMvc.perform(multipart("/api/v1/profiles/" + profileId + "/image")
						.file(secondJpeg)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andReturn();

		String secondUrl = JsonPath.read(
				secondUploadResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
				"$.data.profileImageUrl"
		);
		assertThat(uploadedKeys).hasSize(2);
		String secondKey = uploadedKeys.get(1);
		assertThat(secondUrl).isEqualTo(PUBLIC_BASE_URL + "/" + secondKey);
		assertThat(deletedKeys).containsExactly(firstKey);

		// 삭제 -> profileImageUrl null + 2차 키 삭제
		mockMvc.perform(delete("/api/v1/profiles/" + profileId + "/image")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("프로필 이미지가 삭제되었습니다."))
				.andExpect(jsonPath("$.data.profileImageUrl").value((Object) null));
		assertThat(deletedKeys).containsExactly(firstKey, secondKey);

		// 이미 없는 상태에서 재삭제 -> 멱등 200 OK, 추가 R2 삭제 없음
		mockMvc.perform(delete("/api/v1/profiles/" + profileId + "/image")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profileImageUrl").value((Object) null));
		assertThat(deletedKeys).containsExactly(firstKey, secondKey);
	}

	@Test
	@DisplayName("CAREGIVER_EDITOR는 업로드·삭제가 가능하고, CAREGIVER_VIEWER는 403, 비정상 파일은 400, R2 장애는 502를 반환한다")
	void roleValidationInvalidFileAndStorageFailure() throws Exception {
		String ownerToken = signupAndGetAccessToken("role-owner@yakieum.com", "Password123!", "오너");
		String editorToken = signupAndGetAccessToken("role-editor@yakieum.com", "Password123!", "에디터");
		String viewerToken = signupAndGetAccessToken("role-viewer@yakieum.com", "Password123!", "뷰어");
		long profileId = getFirstProfileId(ownerToken);

		Profile profile = profileRepository.findById(profileId).orElseThrow();
		User editor = userRepository.findByEmail("role-editor@yakieum.com").orElseThrow();
		User viewer = userRepository.findByEmail("role-viewer@yakieum.com").orElseThrow();

		profileShareRepository.save(ProfileShare.builder()
				.profile(profile)
				.sharedUser(editor)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.build());
		profileShareRepository.save(ProfileShare.builder()
				.profile(profile)
				.sharedUser(viewer)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.build());

		MockMultipartFile validFile = new MockMultipartFile(
				"file",
				"valid.jpg",
				MediaType.IMAGE_JPEG_VALUE,
				createSampleJpegBytes(120, 120)
		);

		// VIEWER는 403 PROFILE_ACCESS_DENIED
		mockMvc.perform(multipart("/api/v1/profiles/" + profileId + "/image")
						.file(validFile)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));
		verify(objectStorageClient, never()).upload(anyString(), any(byte[].class), anyString());

		// EDITOR는 업로드 가능
		mockMvc.perform(multipart("/api/v1/profiles/" + profileId + "/image")
						.file(validFile)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.myRole").value("CAREGIVER_EDITOR"));

		// 비정상 파일 -> 400 PROFILE_IMAGE_INVALID
		MockMultipartFile invalidFile = new MockMultipartFile(
				"file",
				"bad.txt",
				MediaType.TEXT_PLAIN_VALUE,
				"not-an-image".getBytes(StandardCharsets.UTF_8)
		);
		mockMvc.perform(multipart("/api/v1/profiles/" + profileId + "/image")
						.file(invalidFile)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_IMAGE_INVALID.getCode()));

		// R2 업로드 실패 -> 502 STORAGE_UPLOAD_FAILED 및 기존 URL 유지
		String existingUrl = profileRepository.findById(profileId).orElseThrow().getProfileImageUrl();
		doThrow(new BusinessException(ErrorCode.STORAGE_UPLOAD_FAILED))
				.when(objectStorageClient).upload(anyString(), any(byte[].class), anyString());

		mockMvc.perform(multipart("/api/v1/profiles/" + profileId + "/image")
						.file(validFile)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value(ErrorCode.STORAGE_UPLOAD_FAILED.getCode()));

		assertThat(profileRepository.findById(profileId).orElseThrow().getProfileImageUrl())
				.isEqualTo(existingUrl);
	}

	@Test
	@DisplayName("프로필 삭제 및 회원탈퇴 시 소유 프로필의 R2 이미지가 AFTER_COMMIT으로 연쇄 정리되고, 실패 시 삭제되지 않는다")
	void cascadeDeletesR2ObjectsOnProfileDeleteAndUserWithdrawAfterCommit() throws Exception {
		String token = signupAndGetAccessToken("cascade@yakieum.com", "Password123!", "연쇄정리");
		long selfProfileId = getFirstProfileId(token);

		// 추가 가족 프로필 2개 생성 (parent1: 개별 삭제 대상, parent2: 회원탈퇴 연쇄 삭제 대상)
		long parent1Id = createFamilyProfile(token, "어머니");
		long parent2Id = createFamilyProfile(token, "아버지");

		MockMultipartFile sample = new MockMultipartFile(
				"file",
				"avatar.jpg",
				MediaType.IMAGE_JPEG_VALUE,
				createSampleJpegBytes(100, 100)
		);

		mockMvc.perform(multipart("/api/v1/profiles/" + selfProfileId + "/image")
						.file(sample)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());
		mockMvc.perform(multipart("/api/v1/profiles/" + parent1Id + "/image")
						.file(sample)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());
		mockMvc.perform(multipart("/api/v1/profiles/" + parent2Id + "/image")
						.file(sample)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());

		assertThat(uploadedKeys).hasSize(3);
		String selfKey = uploadedKeys.get(0);
		String parent1Key = uploadedKeys.get(1);
		String parent2Key = uploadedKeys.get(2);

		// 1. SELF 프로필 삭제 시도 -> 400 실패, R2 삭제 호출 없음
		mockMvc.perform(delete("/api/v1/profiles/" + selfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_SELF_DELETE_FORBIDDEN.getCode()));
		assertThat(deletedKeys).isEmpty();

		// 2. 일반 가족 프로필(parent1) 삭제 -> 커밋 후 parent1Key만 R2 정리
		mockMvc.perform(delete("/api/v1/profiles/" + parent1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());
		assertThat(deletedKeys).containsExactly(parent1Key);

		// 3. 잘못된 비밀번호로 회원탈퇴 시도 -> 400 실패, 남은 R2 객체 삭제 없음
		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\":\"WrongPassword!1\"}"))
				.andExpect(status().isBadRequest());
		assertThat(deletedKeys).containsExactly(parent1Key);

		// 4. 정상 회원탈퇴 -> 커밋 후 selfKey, parent2Key 모두 R2 연쇄 정리
		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\":\"Password123!\"}"))
				.andExpect(status().isOk());

		verify(objectStorageClient, times(1)).delete(eq(selfKey));
		verify(objectStorageClient, times(1)).delete(eq(parent1Key));
		verify(objectStorageClient, times(1)).delete(eq(parent2Key));
		assertThat(deletedKeys).containsExactlyInAnyOrder(parent1Key, selfKey, parent2Key);
	}

	@Test
	@DisplayName("Flyway V6__phase18_profile_image.sql 마이그레이션 스크립트가 profiles 이미지 컬럼을 포함한다")
	void flywayV6MigrationScriptExistsWithProfileImageColumns() throws Exception {
		ClassPathResource migration = new ClassPathResource("db/migration/V6__phase18_profile_image.sql");
		assertThat(migration.exists()).isTrue();
		String sql = migration.getContentAsString(StandardCharsets.UTF_8);
		assertThat(sql)
				.contains("ALTER TABLE profiles")
				.contains("profile_image_key")
				.contains("profile_image_url");
	}

	private String signupAndGetAccessToken(String email, String password, String name) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "%s",
								  "name": "%s"
								}
								""".formatted(email, password, name)))
				.andExpect(status().isCreated())
				.andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.data.accessToken");
	}

	private long getFirstProfileId(String accessToken) throws Exception {
		MvcResult result = mockMvc.perform(get("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andReturn();
		Number id = JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.data[0].profileId");
		return id.longValue();
	}

	private long createFamilyProfile(String accessToken, String name) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "%s",
								  "relationship": "PARENT"
								}
								""".formatted(name)))
				.andExpect(status().isCreated())
				.andReturn();
		Number id = JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.data.profileId");
		return id.longValue();
	}

	private byte[] createSampleJpegBytes(int width, int height) throws Exception {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = image.createGraphics();
		graphics.setColor(Color.DARK_GRAY);
		graphics.fillRect(0, 0, width, height);
		graphics.dispose();

		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		ImageIO.write(image, "jpg", baos);
		return baos.toByteArray();
	}
}
