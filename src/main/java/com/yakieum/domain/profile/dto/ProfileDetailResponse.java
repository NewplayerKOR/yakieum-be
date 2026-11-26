package com.yakieum.domain.profile.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.yakieum.domain.profile.entity.AgeGroupWarningTarget;
import com.yakieum.domain.profile.entity.Gender;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 프로필 상세 정보 및 생활 슬롯 시각 응답 DTO (API_SPEC.md 5.1, 5.3절).
 */
public record ProfileDetailResponse(
		Long profileId,
		Long ownerUserId,
		String name,
		RelationshipType relationship,
		LocalDate birthDate,
		Integer age,
		AgeGroupWarningTarget ageGroupWarningTarget,
		Gender gender,
		boolean pregnantOrNursing,
		String allergyMemo,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm:ss")
		LocalTime morningSlotTime,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm:ss")
		LocalTime lunchSlotTime,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm:ss")
		LocalTime dinnerSlotTime,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm:ss")
		LocalTime bedtimeSlotTime,
		int missedThresholdMinutes,
		String profileImageUrl,
		ProfileRole myRole
) {

	public static ProfileDetailResponse of(Profile profile, ProfileRole myRole, LocalDate today) {
		Integer age = AgeGroupWarningTarget.calculateAge(profile.getBirthDate(), today);
		AgeGroupWarningTarget ageGroupWarningTarget = AgeGroupWarningTarget.fromBirthDate(
				profile.getBirthDate(),
				today
		);
		return new ProfileDetailResponse(
				profile.getId(),
				profile.getOwnerUser().getId(),
				profile.getName(),
				profile.getRelationship(),
				profile.getBirthDate(),
				age,
				ageGroupWarningTarget,
				profile.getGender(),
				profile.isPregnantOrNursing(),
				profile.getAllergyMemo(),
				profile.getMorningSlotTime(),
				profile.getLunchSlotTime(),
				profile.getDinnerSlotTime(),
				profile.getBedtimeSlotTime(),
				profile.getMissedThresholdMinutes(),
				profile.getProfileImageUrl(),
				myRole
		);
	}
}
