package com.yakieum.domain.profile.entity;

import com.yakieum.domain.user.entity.User;
import com.yakieum.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

/**
 * 실제 약물을 복용하는 대상자(본인, 부모님, 자녀 등)의 기본 정보, 생활 시간대 슬롯 기준 시각 및 아바타 이미지 정보를 관리하는 엔티티이다.
 *
 * <p>소유 회원({@code ownerUser})과의 연관 관계는 단방향 {@code @ManyToOne(fetch = FetchType.LAZY)}로 유지하며,
 * 생년월일과 임신·수유 여부는 의약품 DUR 안전성 경고 평가 기준으로 활용한다.
 */
@Getter
@Entity
@Table(
		name = "profiles",
		indexes = {
				@Index(name = "idx_profiles_owner_user_id", columnList = "owner_user_id")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Profile extends BaseTimeEntity {

	// 프로필 생성 시 생활 시간대 슬롯 또는 미복용 유예 시간이 생략되면 적용하는 도메인 기본값이다.
	public static final LocalTime DEFAULT_MORNING_SLOT = LocalTime.of(8, 0);
	public static final LocalTime DEFAULT_LUNCH_SLOT = LocalTime.of(12, 30);
	public static final LocalTime DEFAULT_DINNER_SLOT = LocalTime.of(18, 30);
	public static final LocalTime DEFAULT_BEDTIME_SLOT = LocalTime.of(22, 30);
	public static final int DEFAULT_MISSED_THRESHOLD_MINUTES = 120;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "owner_user_id", nullable = false)
	private User ownerUser;

	@Column(name = "name", nullable = false, length = 100)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(name = "relationship", nullable = false, length = 30)
	private RelationshipType relationship = RelationshipType.SELF;

	@Column(name = "birth_date")
	private LocalDate birthDate;

	@Enumerated(EnumType.STRING)
	@Column(name = "gender", length = 20)
	private Gender gender;

	// 임부금기 DUR 경고 평가 대상으로 활용하는 임신·수유 여부 플래그이다.
	@ColumnDefault("false")
	@Column(name = "pregnant_or_nursing", nullable = false)
	private boolean pregnantOrNursing = false;

	@Column(name = "allergy_memo", columnDefinition = "TEXT")
	private String allergyMemo;

	@Column(name = "morning_slot_time", nullable = false)
	private LocalTime morningSlotTime = DEFAULT_MORNING_SLOT;

	@Column(name = "lunch_slot_time", nullable = false)
	private LocalTime lunchSlotTime = DEFAULT_LUNCH_SLOT;

	@Column(name = "dinner_slot_time", nullable = false)
	private LocalTime dinnerSlotTime = DEFAULT_DINNER_SLOT;

	@Column(name = "bedtime_slot_time", nullable = false)
	private LocalTime bedtimeSlotTime = DEFAULT_BEDTIME_SLOT;

	// 복약 예정 시각 경과 후 미복용(MISSED)으로 판정하고 보호자 알림을 발송하기까지의 유예 시간(분)이다.
	@Column(name = "missed_threshold_minutes", nullable = false)
	private int missedThresholdMinutes = DEFAULT_MISSED_THRESHOLD_MINUTES;

	// Cloudflare R2 오브젝트 삭제·교체 정리용 내부 키와 클라이언트 노출용 공개 URL을 분리해 보관한다.
	@Column(name = "profile_image_key", length = 255)
	private String profileImageKey;

	@Column(name = "profile_image_url", length = 500)
	private String profileImageUrl;

	/**
	 * 복용 대상자 프로필 엔티티를 생성한다.
	 *
	 * <p>관계 유형, 임신·수유 여부, 4개 생활 시간대 슬롯, 미복용 유예 시간이 {@code null}이면 도메인 기본값으로 초기화한다.
	 */

	@Builder
	public Profile(
			User ownerUser,
			String name,
			RelationshipType relationship,
			LocalDate birthDate,
			Gender gender,
			Boolean pregnantOrNursing,
			String allergyMemo,
			LocalTime morningSlotTime,
			LocalTime lunchSlotTime,
			LocalTime dinnerSlotTime,
			LocalTime bedtimeSlotTime,
			Integer missedThresholdMinutes
	) {
		this.ownerUser = ownerUser;
		this.name = name;
		this.relationship = relationship != null ? relationship : RelationshipType.SELF;
		this.birthDate = birthDate;
		this.gender = gender;
		this.pregnantOrNursing = Boolean.TRUE.equals(pregnantOrNursing);
		this.allergyMemo = allergyMemo;
		this.morningSlotTime = morningSlotTime != null ? morningSlotTime : DEFAULT_MORNING_SLOT;
		this.lunchSlotTime = lunchSlotTime != null ? lunchSlotTime : DEFAULT_LUNCH_SLOT;
		this.dinnerSlotTime = dinnerSlotTime != null ? dinnerSlotTime : DEFAULT_DINNER_SLOT;
		this.bedtimeSlotTime = bedtimeSlotTime != null ? bedtimeSlotTime : DEFAULT_BEDTIME_SLOT;
		this.missedThresholdMinutes = missedThresholdMinutes != null
				? missedThresholdMinutes
				: DEFAULT_MISSED_THRESHOLD_MINUTES;
	}

	/**
	 * 전달된 non-null 항목만 선택적으로 갱신하여 프로필 기본 정보와 생활 시간대 슬롯 설정을 부분 수정한다.
	 *
	 * <p>{@code name}은 공백 문자열이 들어오면 기존 값을 유지한다.
	 */
	public void updateProfile(
			String name,
			RelationshipType relationship,
			LocalDate birthDate,
			Gender gender,
			Boolean pregnantOrNursing,
			String allergyMemo,
			LocalTime morningSlotTime,
			LocalTime lunchSlotTime,
			LocalTime dinnerSlotTime,
			LocalTime bedtimeSlotTime,
			Integer missedThresholdMinutes
	) {
		if (name != null && !name.isBlank()) {
			this.name = name;
		}
		if (relationship != null) {
			this.relationship = relationship;
		}
		if (birthDate != null) {
			this.birthDate = birthDate;
		}
		if (gender != null) {
			this.gender = gender;
		}
		if (pregnantOrNursing != null) {
			this.pregnantOrNursing = pregnantOrNursing;
		}
		if (allergyMemo != null) {
			this.allergyMemo = allergyMemo;
		}
		if (morningSlotTime != null) {
			this.morningSlotTime = morningSlotTime;
		}
		if (lunchSlotTime != null) {
			this.lunchSlotTime = lunchSlotTime;
		}
		if (dinnerSlotTime != null) {
			this.dinnerSlotTime = dinnerSlotTime;
		}
		if (bedtimeSlotTime != null) {
			this.bedtimeSlotTime = bedtimeSlotTime;
		}
		if (missedThresholdMinutes != null) {
			this.missedThresholdMinutes = missedThresholdMinutes;
		}
	}

	/**
	 * 프로필 아바타 이미지의 내부 R2 오브젝트 키와 공개 조회 URL을 함께 갱신한다 (SRS.md 5.19절).
	 */
	public void updateProfileImage(String profileImageKey, String profileImageUrl) {
		this.profileImageKey = profileImageKey;
		this.profileImageUrl = profileImageUrl;
	}

	/**
	 * 프로필 아바타 이미지의 R2 키와 URL을 모두 비워 기본 아바타 상태로 복원한다.
	 */
	public void clearProfileImage() {
		this.profileImageKey = null;
		this.profileImageUrl = null;
	}
}
