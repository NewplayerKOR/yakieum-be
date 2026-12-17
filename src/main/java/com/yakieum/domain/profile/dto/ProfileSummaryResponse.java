package com.yakieum.domain.profile.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yakieum.domain.profile.entity.AgeGroupWarningTarget;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import java.time.LocalDate;

/**
 * 접근 가능한 프로필 목록(소유 + 공유 수락) 조회 응답 DTO이다 (API_SPEC.md 5.2절).
 *
 * <p>클래스 레벨 {@code @JsonInclude(NON_NULL)}로 소유 프로필의 {@code ownerName} 같은 불필요한 null 필드를 생략하되,
 * {@code profileImageUrl}은 기본 아바타 상태를 클라이언트가 명시적으로 판별할 수 있도록 {@code @JsonInclude(ALWAYS)}로 항상 직렬화한다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProfileSummaryResponse(
		Long profileId,
		String name,
		RelationshipType relationship,
		LocalDate birthDate,
		AgeGroupWarningTarget ageGroupWarningTarget,
		boolean pregnantOrNursing,
		@JsonInclude(JsonInclude.Include.ALWAYS)
		String profileImageUrl,
		ProfileRole myRole,
		boolean isShared,
		String ownerName,
		long activeMedicationCount
) {

	/**
	 * 요청 회원이 소유(OWNER)한 프로필의 요약 응답을 생성한다.
	 * 본인 소유이므로 {@code ownerName}은 null로 두어 응답에서 생략한다.
	 */
	public static ProfileSummaryResponse ofOwned(
			Profile profile,
			boolean isShared,
			long activeMedicationCount,
			LocalDate today
	) {
		return new ProfileSummaryResponse(
				profile.getId(),
				profile.getName(),
				profile.getRelationship(),
				profile.getBirthDate(),
				AgeGroupWarningTarget.fromBirthDate(profile.getBirthDate(), today),
				profile.isPregnantOrNursing(),
				profile.getProfileImageUrl(),
				ProfileRole.OWNER,
				isShared,
				null,
				activeMedicationCount
		);
	}

	/**
	 * 타인으로부터 공유 수락(ACCEPTED)한 프로필의 요약 응답을 생성한다.
	 * 공유 상태({@code isShared})를 true로 고정하고 소유자 이름({@code ownerName})을 함께 노출한다.
	 */
	public static ProfileSummaryResponse ofShared(
			Profile profile,
			ProfileRole myRole,
			long activeMedicationCount,
			LocalDate today
	) {
		return new ProfileSummaryResponse(
				profile.getId(),
				profile.getName(),
				profile.getRelationship(),
				profile.getBirthDate(),
				AgeGroupWarningTarget.fromBirthDate(profile.getBirthDate(), today),
				profile.isPregnantOrNursing(),
				profile.getProfileImageUrl(),
				myRole,
				true,
				profile.getOwnerUser().getName(),
				activeMedicationCount
		);
	}
}
