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
 * 필요시 복용(PRN) 기록 생성, 기간별 조회 및 삭제를 담당하는 서비스이다 (SRS.md 5.12.2절, API_SPEC.md 12.1~12.3절).
 *
 * <p>최소 복용 간격 또는 1일 최대 복용 횟수 안전 가드에 위반되면 기본적으로 {@code 409 Conflict}
 * ({@code PRN_SAFETY_GUARD_TRIGGERED}) 예외로 생성을 차단하며, 사용자가 경고를 확인하고
 * {@code force = true}로 재요청한 경우에만 {@code safetyOverride = true}를 기록해 저장을 허용한다.
 * 생성 시 실제 복용량만큼 약물 잔여 수량을 차감하고 삭제 시 복원하며, 생성 메서드에는
 * {@link AwaitWebPushDispatch}를 부착해 트랜잭션 커밋 이후 보호자 Web Push 발송 완료를 대기한다.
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
	 * 필요시 복용(PRN) 기록을 생성한다 ({@code POST /api/v1/profiles/{profileId}/intake-logs/prn}).
	 *
	 * <p>{@code EDITOR} 이상 권한과 대상 약물의 PRN 여부를 검증한다. {@code takenAt}이 생략되면 프로필 소유자
	 * 타임존 기준 현재 시각을, {@code dosageAmount}가 생략되면 약물의 기본 1회 복용량을 적용한다.
	 * 안전 가드 위반 시 {@code force != true}이면 예외로 차단하고, {@code force == true}이면 오버라이드 플래그를
	 * 기록한 뒤 잔여 수량을 차감하고 체크 본인을 제외한 소유자·수신 동의 보호자에게 {@code CAREGIVER_TAKEN_ALERT}를 발행한다.
	 *
	 * @param userId 기록을 생성하는 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param request PRN 복용 기록 생성 요청 DTO
	 * @return 저장된 PRN 복용 기록 응답 DTO
	 * @throws BusinessException PRN 약물이 아니거나 안전 가드 위반 상태에서 {@code force != true}이면 예외를 발생시킨다.
	 */
	@AwaitWebPushDispatch
	@Transactional
	public PrnIntakeLogResponse createPrnIntakeLog(
			Long userId,
			Long profileId,
			PrnIntakeCreateRequest request
	) {
		// 1. 편집 권한 및 대상 약물의 PRN 여부를 검증한다.
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = medicationRepository.findWithDrugCacheByIdAndProfileId(
						request.medicationId(),
						profileId
				)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));

		if (!medication.isPrn()) {
			throw new BusinessException(ErrorCode.MEDICATION_NOT_PRN);
		}

		// 2. 복용 시각·복용량 기본값을 보정하고 최소 간격·1일 최대 횟수 안전 가드를 평가한다(위반 시 force=true만 통과).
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

		// 3. 실제 복용량만큼 잔여 수량을 차감하고 PRN 기록 저장 후 보호자 Web Push 알림을 발행한다.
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
	 * 특정 프로필의 기간별 필요시 복용(PRN) 이력을 최신순({@code takenAt DESC, id DESC})으로 조회한다
	 * ({@code GET /api/v1/profiles/{profileId}/intake-logs/prn}).
	 *
	 * <p>{@code VIEWER} 이상 권한을 검증하며, {@code startDate} 생략 시 프로필 소유자 타임존 기준 오늘,
	 * {@code endDate} 생략 시 {@code startDate}와 동일 일자로 처리한다. 타임존 일자 경계를 정확히 반영하기 위해
	 * 반개구간 {@code [startDate 00:00, (endDate + 1) 00:00)}으로 조회한다.
	 *
	 * @param userId 조회를 요청하는 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param startDate 조회 시작일({@code null}이면 프로필 타임존 기준 오늘)
	 * @param endDate 조회 종료일({@code null}이면 시작일과 동일)
	 * @return 최신순 정렬된 PRN 복용 이력 응답 목록
	 * @throws BusinessException 종료일이 시작일보다 앞서면 예외를 발생시킨다.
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
	 * {@code EDITOR} 이상 권한으로 필요시 복용(PRN) 기록을 삭제하고, 생성 시 차감했던 복용량({@code dosageAmount})을
	 * 약물 잔여 수량에 복원한다 ({@code DELETE /api/v1/profiles/{profileId}/intake-logs/prn/{prnLogId}}).
	 *
	 * @param userId 삭제를 요청하는 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param prnLogId 삭제할 PRN 기록 ID
	 * @throws BusinessException 대상 기록이 없거나 타 프로필 소속이면 예외를 발생시킨다.
	 */
	@Transactional
	public void deletePrnIntakeLog(Long userId, Long profileId, Long prnLogId) {
		profileAccessValidator.validateEditorOrAbove(profileId, userId);

		PrnIntakeLog prnLog = prnIntakeLogRepository.findWithDetailsByIdAndProfileId(prnLogId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PRN_INTAKE_LOG_NOT_FOUND));

		prnLog.getMedication().restoreQuantity(prnLog.getDosageAmount());
		prnIntakeLogRepository.delete(prnLog);
	}

	/**
	 * 최소 복용 간격({@code minIntervalHours})과 1일 최대 복용 횟수({@code maxDailyDoses}) 안전 가드를 순차 평가한다.
	 *
	 * <p>최소 복용 간격 위반 검사가 우선하며, 위반이 감지되면 사용자 안내 사유 문자열을 반환하고 모두 통과하면 {@code null}을 반환한다.
	 * 1일 최대 횟수는 {@code takenAt}을 프로필 소유자 타임존의 로컬 일자로 환산한 반개구간 {@code [dayStart, nextDayStart)} 기준으로 집계한다.
	 */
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

	/**
	 * PRN 복용 기록 저장 시 체크 본인을 제외한 프로필 소유자와 알림 수신 동의 보호자에게
	 * {@code CAREGIVER_TAKEN_ALERT} Web Push 이벤트를 발행한다.
	 *
	 * <p>비경구 투여경로({@link AdministrationRoute#isNonOral}) 약물은 {@code 사용}, 경구 약물은 {@code 복용}으로 본문을 분기한다.
	 */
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

	/**
	 * 프로필 소유자의 타임존을 해석하며, 미설정 또는 유효하지 않은 값이면 기본값({@code Asia/Seoul})으로 폴백한다.
	 */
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
