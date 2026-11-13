package com.phillog.domain.profile.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.phillog.domain.profile.entity.AgeGroupWarningTarget;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileRole;
import com.phillog.domain.profile.entity.RelationshipType;
import java.time.LocalDate;

/**
 * 접근 가능한 프로필 목록 조회 응답 DTO (API_SPEC.md 5.2절).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProfileSummaryResponse(
		Long profileId,
		String name,
		RelationshipType relationship,
		LocalDate birthDate,
		AgeGroupWarningTarget ageGroupWarningTarget,
		boolean pregnantOrNursing,
		ProfileRole myRole,
		boolean isShared,
		String ownerName,
		long activeMedicationCount
) {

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
				ProfileRole.OWNER,
				isShared,
				null,
				activeMedicationCount
		);
	}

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
				myRole,
				true,
				profile.getOwnerUser().getName(),
				activeMedicationCount
		);
	}
}
