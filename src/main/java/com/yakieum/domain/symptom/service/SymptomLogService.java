package com.yakieum.domain.symptom.service;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.symptom.dto.SymptomLogCreateRequest;
import com.yakieum.domain.symptom.dto.SymptomLogResponse;
import com.yakieum.domain.symptom.dto.SymptomLogUpdateRequest;
import com.yakieum.domain.symptom.entity.SymptomLog;
import com.yakieum.domain.symptom.repository.SymptomLogRepository;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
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
 * 복약 이상반응·증상 메모 CRUD 및 기간·약물 필터 페이징 조회를 담당하는 서비스이다 (SRS.md 5.12.4절, API_SPEC.md 12.6~12.9절).
 *
 * <p>목록 조회는 {@code VIEWER} 이상, 등록·수정·삭제는 {@code EDITOR} 이상 권한을 {@link ProfileAccessValidator}로 검증한다.
 * 선택 연결 대상({@code medicationId}, {@code intakeLogId})은 반드시 대상 {@code profileId} 소속인지 교차 검증해
 * 타 프로필 데이터 참조를 차단한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SymptomLogService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	// Bean Validation을 거치지 않는 내부 호출에서도 태그 상한을 보장하기 위한 검증 한도이다.
	private static final int MAX_SYMPTOM_TAGS = 10;
	// 목록 페이징 기본 크기와 과다 조회 방지를 위한 페이지 상한이다.
	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 50;

	private final SymptomLogRepository symptomLogRepository;
	private final MedicationRepository medicationRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final UserRepository userRepository;
	private final ProfileAccessValidator profileAccessValidator;

	/**
	 * 복약 이상반응·증상 메모를 등록한다 (POST /api/v1/profiles/{profileId}/symptoms).
	 *
	 * <p>선택적으로 전달된 {@code medicationId}와 {@code intakeLogId}가 동일 프로필 소속인지 교차 검증한다.
	 * {@code occurredAt}이 생략되면 프로필 소유자 타임존 기준 현재 시각을 기록하며, 증상 태그는 공백·중복을 제거해 저장한다.
	 *
	 * @param userId 증상 기록을 등록하는 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param request 증상 메모 등록 요청 DTO
	 * @return 저장된 증상 메모 단건 응답 DTO
	 * @throws BusinessException 편집 권한이 없거나, 연결 대상 약물·복약 기록이 타 프로필 소속·미존재이거나, 태그 개수가 상한을 초과하면 예외를 발생시킨다.
	 */
	@Transactional
	public SymptomLogResponse createSymptomLog(
			Long userId,
			Long profileId,
			SymptomLogCreateRequest request
	) {
		// 1. EDITOR 이상 권한과 선택 연결 대상(약물·복약 기록)의 동일 프로필 소속 여부를 교차 검증한다.
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = resolveMedicationIfPresent(request.medicationId(), profileId);
		IntakeLog intakeLog = resolveIntakeLogIfPresent(request.intakeLogId(), profileId);
		User recorder = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		// 2. 발생 시각 미지정 시 프로필 소유자 타임존 현재 시각을 적용하고 증상 태그·메모를 정규화해 저장한다.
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
	 * 복약 이상반응·증상 메모 목록을 기간·약물 필터 및 최신순({@code occurredAt DESC, id DESC})으로 페이징 조회한다 (GET /api/v1/profiles/{profileId}/symptoms).
	 *
	 * <p>음수 페이지 번호는 0으로, 0 이하 크기는 기본값(20)으로, 상한(50)을 초과한 크기는 50으로 보정한다.
	 * 날짜 필터는 프로필 소유자 타임존 기준 반열린 구간({@code [startDate 00:00, endDate+1일 00:00)})으로 변환해 경계 누락을 방지한다.
	 *
	 * @param userId 조회를 요청한 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param startDate 조회 시작일(포함, 선택)
	 * @param endDate 조회 종료일(포함, 선택)
	 * @param medicationId 특정 약물 필터 ID(선택)
	 * @param page 0부터 시작하는 페이지 번호
	 * @param size 페이지당 조회 건수(1~50 범위로 보정)
	 * @return 페이징된 증상 메모 응답 목록
	 * @throws BusinessException 조회 권한이 없거나 종료일이 시작일보다 앞서면 예외를 발생시킨다.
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
		// 1. VIEWER 이상 권한과 기간 역전 여부를 검증하고 페이지 파라미터를 안전 범위로 보정한다.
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

		// 2. 프로필 소유자 타임존 기준으로 조회 날짜를 반열린 시각 구간([startInclusive, endExclusive))으로 변환한다.
		ZoneId zoneId = resolveZoneId(profile);
		OffsetDateTime startInclusive = startDate != null
				? startDate.atStartOfDay(zoneId).toOffsetDateTime()
				: null;
		OffsetDateTime endExclusive = endDate != null
				? endDate.plusDays(1).atStartOfDay(zoneId).toOffsetDateTime()
				: null;

		// 3. 프로필 고정 조건과 선택 필터(기간·약물)를 조합해 최신순 페이징 조회한다.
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
	 *
	 * <p>요청에 {@code medicationId}나 {@code intakeLogId}가 전달된 경우에만 동일 프로필 소속 교차 검증을 수행해 교체한다.
	 *
	 * @param userId 수정을 요청한 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param symptomLogId 수정할 증상 메모 ID
	 * @param request 부분 수정 요청 DTO
	 * @return 수정 반영된 증상 메모 응답 DTO
	 * @throws BusinessException 편집 권한이 없거나, 증상 메모 또는 변경 대상 약물·복약 기록을 해당 프로필에서 찾을 수 없으면 예외를 발생시킨다.
	 */
	@Transactional
	public SymptomLogResponse updateSymptomLog(
			Long userId,
			Long profileId,
			Long symptomLogId,
			SymptomLogUpdateRequest request
	) {
		// 1. EDITOR 이상 권한과 대상 증상 기록의 프로필 소속 여부를 확인한다.
		profileAccessValidator.validateEditorOrAbove(profileId, userId);

		SymptomLog symptomLog = symptomLogRepository.findWithDetailsByIdAndProfileId(symptomLogId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.SYMPTOM_LOG_NOT_FOUND));

		// 2. 약물·복약 기록 ID가 전달된 경우에만 동일 프로필 소속 교차 검증을 수행하고 부분 수정한다.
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
	 *
	 * @param userId 삭제를 요청한 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param symptomLogId 삭제할 증상 메모 ID
	 * @throws BusinessException 편집 권한이 없거나 대상 프로필에 해당 증상 메모가 존재하지 않으면 예외를 발생시킨다.
	 */
	@Transactional
	public void deleteSymptomLog(Long userId, Long profileId, Long symptomLogId) {
		profileAccessValidator.validateEditorOrAbove(profileId, userId);

		SymptomLog symptomLog = symptomLogRepository.findWithDetailsByIdAndProfileId(symptomLogId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.SYMPTOM_LOG_NOT_FOUND));

		symptomLogRepository.delete(symptomLog);
	}

	// 선택 약물 ID가 전달되면 대상 프로필 소속 약물인지 교차 검증해 타 프로필 약물 참조를 차단한다.
	private Medication resolveMedicationIfPresent(Long medicationId, Long profileId) {
		if (medicationId == null) {
			return null;
		}
		return medicationRepository.findWithDrugCacheByIdAndProfileId(medicationId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));
	}

	// 선택 복약 기록 ID가 전달되면 대상 프로필 소속 기록인지 교차 검증해 타 프로필 이력 참조를 차단한다.
	private IntakeLog resolveIntakeLogIfPresent(Long intakeLogId, Long profileId) {
		if (intakeLogId == null) {
			return null;
		}
		return intakeLogRepository.findWithDetailsByIdAndProfileId(intakeLogId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INTAKE_LOG_NOT_FOUND));
	}

	// 증상 태그 개수 상한을 검증한 뒤 공백 항목을 제거하고 입력 순서를 유지하며 중복을 제거한다.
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

	// 프로필 소유자 타임존을 우선 해석하며 미설정이거나 유효하지 않은 IANA 타임존이면 Asia/Seoul로 폴백한다.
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
