package com.yakieum.domain.intake.service;

import com.yakieum.domain.intake.dto.PrnIntakeCreateRequest;
import com.yakieum.domain.intake.dto.PrnIntakeLogResponse;
import com.yakieum.domain.intake.entity.PrnIntakeLog;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.event.AwaitWebPushDispatch;
import com.yakieum.domain.notification.event.WebPushDispatchEvent;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 필요시 복용(PRN) 기록 생성(최소 간격·1일 최대 횟수 안전 가드), 기간 조회 및 삭제(잔여 수량 복원) 서비스 (SRS.md 5.12.2절, API_SPEC.md 12.1~12.3절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PrnIntakeLogService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");

	private final PrnIntakeLogRepository prnIntakeLogRepository;
	private final MedicationRepository medicationRepository;
	private final ProfileShareRepository profileShareRepository;
	private final UserRepository userRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 필요시 복용(PRN) 기록을 생성한다 (POST /api/v1/profiles/{profileId}/intake-logs/prn).
	 */
	@AwaitWebPushDispatch
	@Transactional
	public PrnIntakeLogResponse createPrnIntakeLog(
			Long userId,
			Long profileId,
			PrnIntakeCreateRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = medicationRepository.findWithDrugCacheByIdAndProfileId(
						request.medicationId(),
						profileId
				)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));

		if (!medication.isPrn()) {
			throw new BusinessException(ErrorCode.MEDICATION_NOT_PRN);
		}

		ZoneId zoneId = resolveZoneId(profile);
		OffsetDateTime effectiveTakenAt = request.takenAt() != null
				? request.takenAt()
				: OffsetDateTime.now(zoneId);
		BigDecimal effectiveDosageAmount = request.dosageAmount() != null
				? request.dosageAmount()
				: medication.getDosageAmount();
		boolean force = Boolean.TRUE.equals(request.force());

		String violationMessage = evaluateSafetyGuard(medication, effectiveTakenAt, zoneId);
		boolean safetyOverride = false;
		if (violationMessage != null) {
			if (!force) {
				throw new BusinessException(ErrorCode.PRN_SAFETY_GUARD_TRIGGERED, violationMessage);
			}
			safetyOverride = true;
		}

		User checker = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		medication.deductQuantity(effectiveDosageAmount);

		PrnIntakeLog saved = prnIntakeLogRepository.save(PrnIntakeLog.builder()
				.profile(profile)
				.medication(medication)
				.checkedByUser(checker)
				.takenAt(effectiveTakenAt)
				.dosageAmount(effectiveDosageAmount)
				.note(normalizeNote(request.note()))
				.safetyOverride(safetyOverride)
				.build());

		publishCaregiverTakenAlert(profile, checker, saved);
		return PrnIntakeLogResponse.from(saved);
	}

	/**
	 * 특정 프로필의 기간별 필요시 복용(PRN) 이력을 최신순(takenAt DESC, id DESC)으로 조회한다 (GET /api/v1/profiles/{profileId}/intake-logs/prn).
	 */
	public List<PrnIntakeLogResponse> getPrnIntakeLogs(
			Long userId,
			Long profileId,
			LocalDate startDate,
			LocalDate endDate
	) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		ZoneId zoneId = resolveZoneId(profile);

		LocalDate effectiveStart = startDate != null ? startDate : LocalDate.now(zoneId);
		LocalDate effectiveEnd = endDate != null ? endDate : effectiveStart;
		if (effectiveEnd.isBefore(effectiveStart)) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "종료일은 시작일 이후여야 합니다.");
		}

		OffsetDateTime startInclusive = effectiveStart.atStartOfDay(zoneId).toOffsetDateTime();
		OffsetDateTime endExclusive = effectiveEnd.plusDays(1).atStartOfDay(zoneId).toOffsetDateTime();

		return prnIntakeLogRepository.findAllWithDetailsByProfileIdAndTakenAtRange(
						profileId,
						startInclusive,
						endExclusive
				).stream()
				.map(PrnIntakeLogResponse::from)
				.toList();
	}

	/**
	 * 필요시 복용(PRN) 기록을 삭제하고 차감했던 복용량을 잔여 수량에 복원한다 (DELETE /api/v1/profiles/{profileId}/intake-logs/prn/{prnLogId}).
	 */
	@Transactional
	public void deletePrnIntakeLog(Long userId, Long profileId, Long prnLogId) {
		profileAccessValidator.validateEditorOrAbove(profileId, userId);

		PrnIntakeLog prnLog = prnIntakeLogRepository.findWithDetailsByIdAndProfileId(prnLogId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PRN_INTAKE_LOG_NOT_FOUND));

		prnLog.getMedication().restoreQuantity(prnLog.getDosageAmount());
		prnIntakeLogRepository.delete(prnLog);
	}

	private String evaluateSafetyGuard(
			Medication medication,
			OffsetDateTime takenAt,
			ZoneId zoneId
	) {
		if (medication.getMinIntervalHours() != null) {
			Optional<PrnIntakeLog> latestOpt = prnIntakeLogRepository
					.findTopByMedicationIdAndTakenAtLessThanEqualOrderByTakenAtDescIdDesc(
							medication.getId(),
							takenAt
					);
			if (latestOpt.isPresent()) {
				Duration elapsed = Duration.between(latestOpt.get().getTakenAt(), takenAt);
				Duration minInterval = Duration.ofHours(medication.getMinIntervalHours());
				if (elapsed.compareTo(minInterval) < 0) {
					return String.format(
							"최소 복용 간격(%d시간)이 아직 경과하지 않았습니다.",
							medication.getMinIntervalHours()
					);
				}
			}
		}

		if (medication.getMaxDailyDoses() != null) {
			LocalDate targetDate = takenAt.atZoneSameInstant(zoneId).toLocalDate();
			OffsetDateTime dayStart = targetDate.atStartOfDay(zoneId).toOffsetDateTime();
			OffsetDateTime nextDayStart = targetDate.plusDays(1).atStartOfDay(zoneId).toOffsetDateTime();
			long dailyCount = prnIntakeLogRepository
					.countByMedicationIdAndTakenAtGreaterThanEqualAndTakenAtLessThan(
							medication.getId(),
							dayStart,
							nextDayStart
					);
			if (dailyCount >= medication.getMaxDailyDoses()) {
				return String.format(
						"1일 최대 복용 횟수(%d회)에 이미 도달했습니다.",
						medication.getMaxDailyDoses()
				);
			}
		}

		return null;
	}

	private void publishCaregiverTakenAlert(Profile profile, User checker, PrnIntakeLog prnLog) {
		if (profile == null || checker == null) {
			return;
		}

		Set<Long> targetUserIds = new LinkedHashSet<>();
		if (profile.getOwnerUser() != null && profile.getOwnerUser().getId() != null) {
			targetUserIds.add(profile.getOwnerUser().getId());
		}

		if (profile.getId() != null) {
			List<ProfileShare> acceptedAlertShares = profileShareRepository
					.findAcceptedAlertTargetsByProfileId(profile.getId());
			if (acceptedAlertShares != null) {
				for (ProfileShare share : acceptedAlertShares) {
					if (share != null && share.getSharedUser() != null && share.getSharedUser().getId() != null) {
						targetUserIds.add(share.getSharedUser().getId());
					}
				}
			}
		}

		if (checker.getId() != null) {
			targetUserIds.remove(checker.getId());
		}
		if (targetUserIds.isEmpty()) {
			return;
		}

		Medication medication = prnLog.getMedication();
		String groupName = normalizeNote(medication.getGroupName());
		String medicationLabel = groupName != null
				? "[" + groupName + " \u00b7 " + medication.getDisplayName() + "]"
				: "[" + medication.getDisplayName() + "]";

		String actionVerb = AdministrationRoute.isNonOral(medication.getAdministrationRoute()) ? "사용" : "복용";
		String body = String.format(
				"%s님의 %s 필요시 %s(PRN)을 %s님이 기록했습니다.",
				profile.getName(),
				medicationLabel,
				actionVerb,
				checker.getName()
		);
		String url = "/profiles/" + profile.getId() + "/intake-logs";
		String tag = "prn-intake-taken-" + prnLog.getId();

		Map<String, Object> data = new LinkedHashMap<>();
		data.put("type", "CAREGIVER_TAKEN_ALERT");
		data.put("profileId", profile.getId());
		data.put("prnLogId", prnLog.getId());
		data.put("medicationId", medication.getId());
		data.put("prn", true);
		data.put("checkedByUserName", checker.getName());

		WebPushPayload payload = new WebPushPayload(
				"복약 완료 알림",
				body,
				url,
				tag,
				Collections.unmodifiableMap(data)
		);
		applicationEventPublisher.publishEvent(WebPushDispatchEvent.forUsers(targetUserIds, payload));
	}

	private String normalizeNote(String note) {
		return (note != null && !note.isBlank()) ? note.trim() : null;
	}

	private ZoneId resolveZoneId(Profile profile) {
		if (profile != null
				&& profile.getOwnerUser() != null
				&& profile.getOwnerUser().getTimezone() != null
				&& !profile.getOwnerUser().getTimezone().isBlank()) {
			try {
				return ZoneId.of(profile.getOwnerUser().getTimezone().trim());
			} catch (DateTimeException ignored) {
				return DEFAULT_ZONE_ID;
			}
		}
		return DEFAULT_ZONE_ID;
	}
}
