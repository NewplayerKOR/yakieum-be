package com.phillog.domain.symptom.service;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.symptom.dto.SymptomLogCreateRequest;
import com.phillog.domain.symptom.dto.SymptomLogResponse;
import com.phillog.domain.symptom.dto.SymptomLogUpdateRequest;
import com.phillog.domain.symptom.entity.SymptomLog;
import com.phillog.domain.symptom.repository.SymptomLogRepository;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import jakarta.persistence.criteria.Predicate;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 복약 이상반응·증상 메모 CRUD 및 기간·약물 필터 조회 서비스 (SRS.md 5.12.4절, API_SPEC.md 12.6~12.9절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SymptomLogService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	private static final int MAX_SYMPTOM_TAGS = 10;
	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 50;

	private final SymptomLogRepository symptomLogRepository;
	private final MedicationRepository medicationRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final UserRepository userRepository;
	private final ProfileAccessValidator profileAccessValidator;

	/**
	 * 복약 이상반응·증상 메모를 등록한다 (POST /api/v1/profiles/{profileId}/symptoms).
	 */
	@Transactional
	public SymptomLogResponse createSymptomLog(
			Long userId,
			Long profileId,
			SymptomLogCreateRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = resolveMedicationIfPresent(request.medicationId(), profileId);
		IntakeLog intakeLog = resolveIntakeLogIfPresent(request.intakeLogId(), profileId);
		User recorder = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		ZoneId zoneId = resolveZoneId(profile);
		OffsetDateTime occurredAt = request.occurredAt() != null
				? request.occurredAt()
				: OffsetDateTime.now(zoneId);
		List<String> normalizedSymptoms = normalizeSymptomTags(request.symptoms());

		SymptomLog saved = symptomLogRepository.save(SymptomLog.builder()
				.profile(profile)
				.medication(medication)
				.intakeLog(intakeLog)
				.recordedByUser(recorder)
				.occurredAt(occurredAt)
				.severity(request.severity())
				.symptoms(normalizedSymptoms)
				.memo(normalizeMemo(request.memo()))
				.build());

		return SymptomLogResponse.from(saved);
	}

	/**
	 * 복약 이상반응·증상 메모 목록을 기간·약물 필터 및 최신순(occurredAt DESC, id DESC)으로 페이징 조회한다 (GET /api/v1/profiles/{profileId}/symptoms).
	 */
	public PageResponse<SymptomLogResponse> getSymptomLogs(
			Long userId,
			Long profileId,
			LocalDate startDate,
			LocalDate endDate,
			Long medicationId,
			int page,
			int size
	) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();

		if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "종료일은 시작일 이후여야 합니다.");
		}

		int safePage = Math.max(page, 0);
		int safeSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
		Pageable pageable = PageRequest.of(
				safePage,
				safeSize,
				Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"))
		);

		ZoneId zoneId = resolveZoneId(profile);
		OffsetDateTime startInclusive = startDate != null
				? startDate.atStartOfDay(zoneId).toOffsetDateTime()
				: null;
		OffsetDateTime endExclusive = endDate != null
				? endDate.plusDays(1).atStartOfDay(zoneId).toOffsetDateTime()
				: null;

		Specification<SymptomLog> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			predicates.add(cb.equal(root.get("profile").get("id"), profileId));
			if (startInclusive != null) {
				predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), startInclusive));
			}
			if (endExclusive != null) {
				predicates.add(cb.lessThan(root.get("occurredAt"), endExclusive));
			}
			if (medicationId != null) {
				predicates.add(cb.equal(root.get("medication").get("id"), medicationId));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};

		Page<SymptomLogResponse> resultPage = symptomLogRepository.findAll(spec, pageable)
				.map(SymptomLogResponse::from);
		return PageResponse.from(resultPage);
	}

	/**
	 * 복약 이상반응·증상 메모를 부분 수정한다 (PATCH /api/v1/profiles/{profileId}/symptoms/{symptomLogId}).
	 */
	@Transactional
	public SymptomLogResponse updateSymptomLog(
			Long userId,
			Long profileId,
			Long symptomLogId,
			SymptomLogUpdateRequest request
	) {
		profileAccessValidator.validateEditorOrAbove(profileId, userId);

		SymptomLog symptomLog = symptomLogRepository.findWithDetailsByIdAndProfileId(symptomLogId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.SYMPTOM_LOG_NOT_FOUND));

		boolean updateMedication = request.medicationId() != null;
		Medication medication = updateMedication
				? resolveMedicationIfPresent(request.medicationId(), profileId)
				: null;

		boolean updateIntakeLog = request.intakeLogId() != null;
		IntakeLog intakeLog = updateIntakeLog
				? resolveIntakeLogIfPresent(request.intakeLogId(), profileId)
				: null;

		List<String> normalizedSymptoms = request.symptoms() != null
				? normalizeSymptomTags(request.symptoms())
				: null;

		symptomLog.update(
				medication,
				updateMedication,
				intakeLog,
				updateIntakeLog,
				request.occurredAt(),
				request.severity(),
				normalizedSymptoms,
				request.memo()
		);

		return SymptomLogResponse.from(symptomLog);
	}

	/**
	 * 복약 이상반응·증상 메모를 삭제한다 (DELETE /api/v1/profiles/{profileId}/symptoms/{symptomLogId}).
	 */
	@Transactional
	public void deleteSymptomLog(Long userId, Long profileId, Long symptomLogId) {
		profileAccessValidator.validateEditorOrAbove(profileId, userId);

		SymptomLog symptomLog = symptomLogRepository.findWithDetailsByIdAndProfileId(symptomLogId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.SYMPTOM_LOG_NOT_FOUND));

		symptomLogRepository.delete(symptomLog);
	}

	private Medication resolveMedicationIfPresent(Long medicationId, Long profileId) {
		if (medicationId == null) {
			return null;
		}
		return medicationRepository.findWithDrugCacheByIdAndProfileId(medicationId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));
	}

	private IntakeLog resolveIntakeLogIfPresent(Long intakeLogId, Long profileId) {
		if (intakeLogId == null) {
			return null;
		}
		return intakeLogRepository.findWithDetailsByIdAndProfileId(intakeLogId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INTAKE_LOG_NOT_FOUND));
	}

	private List<String> normalizeSymptomTags(List<String> rawSymptoms) {
		if (rawSymptoms == null || rawSymptoms.isEmpty()) {
			return List.of();
		}
		if (rawSymptoms.size() > MAX_SYMPTOM_TAGS) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"증상 태그는 최대 10개까지 입력할 수 있습니다."
			);
		}
		Set<String> deduplicated = new LinkedHashSet<>();
		for (String raw : rawSymptoms) {
			if (raw != null && !raw.isBlank()) {
				deduplicated.add(raw.trim());
			}
		}
		return new ArrayList<>(deduplicated);
	}

	private String normalizeMemo(String memo) {
		return (memo != null && !memo.isBlank()) ? memo.trim() : null;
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
