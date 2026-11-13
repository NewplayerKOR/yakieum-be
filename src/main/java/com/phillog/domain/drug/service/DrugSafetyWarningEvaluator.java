package com.phillog.domain.drug.service;

import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDurCache;
import com.phillog.domain.drug.entity.DurContraindicatedTarget;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.profile.entity.AgeGroupWarningTarget;
import com.phillog.domain.profile.entity.Profile;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 복용 대상자 프로필(연령대, 임부·수유부 여부, 알레르기·기저질환 메모), DUR 8대 안전성 캐시 및
 * 프로필 내 활성 약물/사전체크 후보군과의 병용금기·효능군중복 교차 검증을 수행하는 평가기 (SRS.md 5.6절, API_SPEC.md 6.2절).
 */
@Component
public class DrugSafetyWarningEvaluator {

	public static final String WARNING_TYPE_AGE_CAUTION = "AGE_CAUTION";
	public static final String WARNING_TYPE_PREGNANCY = "PREGNANCY_CONTRAINDICATION";
	public static final String WARNING_TYPE_CONCOMITANT = "CONCOMITANT_CONTRAINDICATION";
	public static final String WARNING_TYPE_EFFICACY_DUPLICATION = "EFFICACY_DUPLICATION";
	public static final String WARNING_TYPE_SPLIT_CAUTION = "SPLIT_CAUTION";
	public static final String WARNING_TYPE_DOSAGE_LIMIT = "DOSAGE_LIMIT";
	public static final String WARNING_TYPE_DURATION_LIMIT = "DURATION_LIMIT";
	public static final String WARNING_TYPE_ALLERGY = "ALLERGY_CONTRAINDICATION";

	public static final String SEVERITY_DANGER = "DANGER";
	public static final String SEVERITY_WARNING = "WARNING";
	public static final String SEVERITY_INFO = "INFO";

	public static final String SOURCE_DUR = "DUR";
	public static final String SOURCE_LABEL_TEXT = "LABEL_TEXT";
	public static final String SOURCE_PROFILE_MEMO = "PROFILE_MEMO";

	public static final String DEFAULT_CONSULTATION_NOTICE =
			"본 의약품 및 DUR 안전 정보는 참고용입니다. 실제 복용 및 변경·중단 여부는 반드시 담당 의사 또는 약사와 상담하세요.";
	public static final String WARNING_CONSULTATION_SUFFIX =
			" 복용 전 담당 의사 또는 약사와 반드시 상담하세요.";

	private static final List<String> CHILD_KEYWORDS = List.of(
			"소아", "영아", "유아", "어린이", "신생아"
	);
	private static final List<String> SENIOR_KEYWORDS = List.of(
			"고령자", "노인"
	);
	private static final Set<String> MEMO_STOPWORDS = Set.of(
			"계열", "항생제", "발진", "이력", "기저질환", "알레르기",
			"병력", "환자", "복용", "주의", "있음", "없음", "약물", "증상"
	);

	/**
	 * 단일 의약품 캐시와 프로필 정보만으로 맞춤형 주의 배지를 평가한다 (기존 2-인자 호환 메서드).
	 */
	public List<DrugWarningResponse> evaluate(DrugCache drugCache, Profile profile) {
		return evaluate(drugCache, null, profile, List.of(), Map.of());
	}

	/**
	 * 의약품 캐시 + DUR 캐시 + 프로필 정보 + 현재 활성 복용 약물 목록(교차 검증 대상)으로 7대 안전 경고를 평가한다.
	 */
	public List<DrugWarningResponse> evaluate(
			DrugCache drugCache,
			DrugDurCache durCache,
			Profile profile,
			List<Medication> activeMedications,
			Map<String, DrugDurCache> peerDurCacheByItemSeq
	) {
		List<CrossCheckCandidate> peerCandidates = toMedicationCandidates(activeMedications, peerDurCacheByItemSeq);
		return evaluateWithCandidates(drugCache, durCache, profile, peerCandidates);
	}

	/**
	 * 일반화된 교차 검증 대상(기존 활성 약물 + 신규 처방 후보)을 받아 7대 안전 경고를 평가한다.
	 */
	public List<DrugWarningResponse> evaluateWithCandidates(
			DrugCache drugCache,
			DrugDurCache durCache,
			Profile profile,
			List<CrossCheckCandidate> peerCandidates
	) {
		if (drugCache == null || profile == null) {
			return List.of();
		}

		List<DrugWarningResponse> warnings = new ArrayList<>();
		evaluateAgeCaution(drugCache, durCache, profile, warnings);
		evaluatePregnancyContraindication(durCache, profile, warnings);
		evaluateCrossInteractions(drugCache, durCache, peerCandidates, warnings);
		evaluateSplitCaution(durCache, warnings);
		evaluateDosageAndDurationLimits(durCache, warnings);
		evaluateAllergyAndConditionKeywords(drugCache, profile, warnings);
		return warnings;
	}

	private void evaluateAgeCaution(
			DrugCache drugCache,
			DrugDurCache durCache,
			Profile profile,
			List<DrugWarningResponse> warnings
	) {
		AgeGroupWarningTarget ageTarget = AgeGroupWarningTarget.fromBirthDate(
				profile.getBirthDate(),
				LocalDate.now()
		);
		String durAgeTaboo = durCache != null ? durCache.getAgeTabooContent() : null;
		String durElderly = durCache != null ? durCache.getElderlyCautionContent() : null;
		String labelCautionText = joinTexts(drugCache.getAtpnWarnQesitm(), drugCache.getAtpnQesitm());

		if (ageTarget == AgeGroupWarningTarget.CHILD) {
			if (hasText(durAgeTaboo)) {
				warnings.add(new DrugWarningResponse(
						WARNING_TYPE_AGE_CAUTION,
						SEVERITY_DANGER,
						SOURCE_DUR,
						AgeGroupWarningTarget.CHILD.name(),
						withConsultation("특정연령대금기 DUR 의약품입니다: " + durAgeTaboo),
						null,
						null,
						null
				));
			} else if (!labelCautionText.isEmpty() && containsAny(labelCautionText, CHILD_KEYWORDS)) {
				warnings.add(new DrugWarningResponse(
						WARNING_TYPE_AGE_CAUTION,
						SEVERITY_WARNING,
						SOURCE_LABEL_TEXT,
						AgeGroupWarningTarget.CHILD.name(),
						withConsultation("소아(만 12세 미만) 복용 시 주의사항이 포함된 의약품입니다."),
						null,
						null,
						null
				));
			}
		} else if (ageTarget == AgeGroupWarningTarget.SENIOR) {
			if (hasText(durElderly)) {
				warnings.add(new DrugWarningResponse(
						WARNING_TYPE_AGE_CAUTION,
						SEVERITY_WARNING,
						SOURCE_DUR,
						AgeGroupWarningTarget.SENIOR.name(),
						withConsultation("고령자(만 65세 이상) 노인주의 DUR 의약품입니다: " + durElderly),
						null,
						null,
						null
				));
			} else if (hasText(durAgeTaboo) && containsAny(durAgeTaboo, SENIOR_KEYWORDS)) {
				warnings.add(new DrugWarningResponse(
						WARNING_TYPE_AGE_CAUTION,
						SEVERITY_DANGER,
						SOURCE_DUR,
						AgeGroupWarningTarget.SENIOR.name(),
						withConsultation("특정연령대금기 DUR 의약품입니다: " + durAgeTaboo),
						null,
						null,
						null
				));
			} else if (!labelCautionText.isEmpty() && containsAny(labelCautionText, SENIOR_KEYWORDS)) {
				warnings.add(new DrugWarningResponse(
						WARNING_TYPE_AGE_CAUTION,
						SEVERITY_WARNING,
						SOURCE_LABEL_TEXT,
						AgeGroupWarningTarget.SENIOR.name(),
						withConsultation("고령자(만 65세 이상) 복용 시 주의사항이 포함된 의약품입니다."),
						null,
						null,
						null
				));
			}
		}
	}

	private void evaluatePregnancyContraindication(
			DrugDurCache durCache,
			Profile profile,
			List<DrugWarningResponse> warnings
	) {
		if (!profile.isPregnantOrNursing() || durCache == null) {
			return;
		}
		if (hasText(durCache.getPregnancyTabooContent())) {
			warnings.add(new DrugWarningResponse(
					WARNING_TYPE_PREGNANCY,
					SEVERITY_DANGER,
					SOURCE_DUR,
					"PREGNANT_OR_NURSING",
					withConsultation("임부·수유부 금기 DUR 의약품입니다: " + durCache.getPregnancyTabooContent()),
					null,
					null,
					null
			));
		}
	}

	private void evaluateCrossInteractions(
			DrugCache targetDrug,
			DrugDurCache targetDur,
			List<CrossCheckCandidate> peerCandidates,
			List<DrugWarningResponse> warnings
	) {
		if (peerCandidates == null || peerCandidates.isEmpty()) {
			return;
		}

		Set<String> emittedConcomitantKeys = new LinkedHashSet<>();
		Set<String> emittedEfficacyKeys = new LinkedHashSet<>();

		for (CrossCheckCandidate peer : peerCandidates) {
			if (peer == null || !hasText(peer.itemSeq())) {
				continue;
			}
			// 자기 자신과 동일한 품목기준코드인 경우 자기 충돌 제외
			if (peer.itemSeq().equals(targetDrug.getItemSeq())) {
				continue;
			}

			String peerIdentityKey = peer.medicationId() != null
					? "MED:" + peer.medicationId()
					: "ITEM:" + peer.itemSeq();

			// 3. 병용금기 (양방향 검사)
			String concomitantReason = findConcomitantReason(targetDrug, targetDur, peer);
			if (hasText(concomitantReason) && emittedConcomitantKeys.add(peerIdentityKey)) {
				String prefix = peer.existingMedication() ? "현재 복용 중인 " : "동시 점검 약물 ";
				warnings.add(new DrugWarningResponse(
						WARNING_TYPE_CONCOMITANT,
						SEVERITY_DANGER,
						SOURCE_DUR,
						peer.itemSeq(),
						withConsultation(prefix + "[" + peer.displayName() + "]과 병용금기입니다: " + concomitantReason),
						peer.medicationId(),
						peer.itemSeq(),
						peer.displayName()
				));
			}

			// 4. 효능군중복 (동일 효능군 코드 또는 효능군명, 서로 다른 itemSeq)
			if (isEfficacyDuplicated(targetDur, peer.durCache()) && emittedEfficacyKeys.add(peerIdentityKey)) {
				String groupLabel = hasText(targetDur.getEfficacyGroupName())
						? targetDur.getEfficacyGroupName()
						: targetDur.getEfficacyGroupCode();
				String prefix = peer.existingMedication() ? "현재 복용 중인 " : "동시 점검 약물 ";
				warnings.add(new DrugWarningResponse(
						WARNING_TYPE_EFFICACY_DUPLICATION,
						SEVERITY_WARNING,
						SOURCE_DUR,
						groupLabel,
						withConsultation(prefix + "[" + peer.displayName() + "]과 동일 효능군(" + groupLabel + ") 중복 복용이 감지되었습니다."),
						peer.medicationId(),
						peer.itemSeq(),
						peer.displayName()
				));
			}
		}
	}

	private void evaluateSplitCaution(DrugDurCache durCache, List<DrugWarningResponse> warnings) {
		if (durCache != null && hasText(durCache.getSplitCautionContent())) {
			warnings.add(new DrugWarningResponse(
					WARNING_TYPE_SPLIT_CAUTION,
					SEVERITY_WARNING,
					SOURCE_DUR,
					"SPLIT_CAUTION",
					withConsultation("서방정분할주의 DUR 의약품입니다(쪼개거나 갈아서 복용 금지): " + durCache.getSplitCautionContent()),
					null,
					null,
					null
			));
		}
	}

	private void evaluateDosageAndDurationLimits(DrugDurCache durCache, List<DrugWarningResponse> warnings) {
		if (durCache == null) {
			return;
		}
		if (hasText(durCache.getDosageCautionContent())) {
			warnings.add(new DrugWarningResponse(
					WARNING_TYPE_DOSAGE_LIMIT,
					SEVERITY_INFO,
					SOURCE_DUR,
					"DOSAGE_LIMIT",
					withConsultation("용량주의 DUR 의약품입니다: " + durCache.getDosageCautionContent()),
					null,
					null,
					null
			));
		}
		if (hasText(durCache.getDurationCautionContent())) {
			warnings.add(new DrugWarningResponse(
					WARNING_TYPE_DURATION_LIMIT,
					SEVERITY_INFO,
					SOURCE_DUR,
					"DURATION_LIMIT",
					withConsultation("투여기간주의 DUR 의약품입니다: " + durCache.getDurationCautionContent()),
					null,
					null,
					null
			));
		}
	}

	private void evaluateAllergyAndConditionKeywords(
			DrugCache drugCache,
			Profile profile,
			List<DrugWarningResponse> warnings
	) {
		String allergyMemo = profile.getAllergyMemo();
		if (allergyMemo == null || allergyMemo.isBlank()) {
			return;
		}

		String fullSafetyText = joinTexts(
				drugCache.getAtpnWarnQesitm(),
				drugCache.getAtpnQesitm(),
				drugCache.getIntrcQesitm(),
				drugCache.getMainIngredient()
		).toLowerCase(Locale.ROOT);

		if (fullSafetyText.isEmpty()) {
			return;
		}

		Set<String> keywords = extractKeywords(allergyMemo);
		for (String keyword : keywords) {
			if (fullSafetyText.contains(keyword.toLowerCase(Locale.ROOT))) {
				warnings.add(new DrugWarningResponse(
						WARNING_TYPE_ALLERGY,
						SEVERITY_WARNING,
						SOURCE_PROFILE_MEMO,
						keyword,
						withConsultation("프로필 알레르기·기저질환 메모('" + keyword + "')와 관련된 주의사항이 포함되어 있습니다."),
						null,
						null,
						null
				));
			}
		}
	}

	private static String findConcomitantReason(
			DrugCache targetDrug,
			DrugDurCache targetDur,
			CrossCheckCandidate peer
	) {
		if (targetDur != null && targetDur.getContraindicatedItems() != null) {
			for (DurContraindicatedTarget item : targetDur.getContraindicatedItems()) {
				if (matchesTarget(item, peer.itemSeq(), peer.displayName(), peer.mainIngredient())) {
					return hasText(item.prohbtContent()) ? item.prohbtContent().trim() : "병용금기 의약품";
				}
			}
		}
		if (peer.durCache() != null && peer.durCache().getContraindicatedItems() != null) {
			for (DurContraindicatedTarget item : peer.durCache().getContraindicatedItems()) {
				if (matchesTarget(
						item,
						targetDrug.getItemSeq(),
						targetDrug.getItemName(),
						targetDrug.getMainIngredient()
				)) {
					return hasText(item.prohbtContent()) ? item.prohbtContent().trim() : "병용금기 의약품";
				}
			}
		}
		return null;
	}

	private static boolean matchesTarget(
			DurContraindicatedTarget contraindication,
			String candidateItemSeq,
			String candidateName,
			String candidateIngredient
	) {
		if (contraindication == null) {
			return false;
		}
		if (hasText(contraindication.mixtureItemSeq()) && hasText(candidateItemSeq)) {
			if (contraindication.mixtureItemSeq().trim().equals(candidateItemSeq.trim())) {
				return true;
			}
		}
		if (hasText(contraindication.mixtureIngrName())) {
			String ingrLower = contraindication.mixtureIngrName().trim().toLowerCase(Locale.ROOT);
			if (ingrLower.length() >= 2) {
				if (hasText(candidateIngredient)
						&& candidateIngredient.toLowerCase(Locale.ROOT).contains(ingrLower)) {
					return true;
				}
				if (hasText(candidateName)
						&& candidateName.toLowerCase(Locale.ROOT).contains(ingrLower)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean isEfficacyDuplicated(DrugDurCache a, DrugDurCache b) {
		if (a == null || b == null) {
			return false;
		}
		if (hasText(a.getEfficacyGroupCode()) && hasText(b.getEfficacyGroupCode())) {
			if (a.getEfficacyGroupCode().trim().equalsIgnoreCase(b.getEfficacyGroupCode().trim())) {
				return true;
			}
		}
		if (hasText(a.getEfficacyGroupName()) && hasText(b.getEfficacyGroupName())) {
			return a.getEfficacyGroupName().trim().equalsIgnoreCase(b.getEfficacyGroupName().trim());
		}
		return false;
	}

	private static List<CrossCheckCandidate> toMedicationCandidates(
			List<Medication> activeMedications,
			Map<String, DrugDurCache> peerDurCacheByItemSeq
	) {
		if (activeMedications == null || activeMedications.isEmpty()) {
			return List.of();
		}
		List<CrossCheckCandidate> candidates = new ArrayList<>();
		for (Medication med : activeMedications) {
			if (med == null || med.getDrugCache() == null || !hasText(med.getDrugCache().getItemSeq())) {
				continue;
			}
			DrugCache peerDrug = med.getDrugCache();
			DrugDurCache peerDur = peerDurCacheByItemSeq != null
					? peerDurCacheByItemSeq.get(peerDrug.getItemSeq())
					: null;
			candidates.add(new CrossCheckCandidate(
					med.getId(),
					peerDrug.getItemSeq(),
					peerDrug.getItemName(),
					peerDrug.getMainIngredient(),
					peerDur,
					true
			));
		}
		return candidates;
	}

	static Set<String> extractKeywords(String memo) {
		String[] tokens = memo.split("[,;/\\s()\\[\\]·]+");
		Set<String> keywords = new LinkedHashSet<>();
		for (String rawToken : tokens) {
			String token = stripTrailingParticles(rawToken.trim());
			if (token.length() >= 2 && !MEMO_STOPWORDS.contains(token)) {
				keywords.add(token);
			}
		}
		return keywords;
	}

	private static String stripTrailingParticles(String token) {
		if (token.length() > 2 && (token.endsWith("에") || token.endsWith("으로") || token.endsWith("로"))) {
			if (token.endsWith("으로") && token.length() > 3) {
				return token.substring(0, token.length() - 2);
			}
			return token.substring(0, token.length() - 1);
		}
		return token;
	}

	private static boolean containsAny(String text, List<String> keywords) {
		for (String keyword : keywords) {
			if (text.contains(keyword)) {
				return true;
			}
		}
		return false;
	}

	private static String withConsultation(String rawMessage) {
		String trimmed = rawMessage == null ? "" : rawMessage.trim();
		if (trimmed.contains("담당 의사 또는 약사")) {
			return trimmed;
		}
		if (!trimmed.endsWith(".")) {
			return trimmed + "." + WARNING_CONSULTATION_SUFFIX;
		}
		return trimmed + WARNING_CONSULTATION_SUFFIX;
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

	private static String joinTexts(String... parts) {
		StringBuilder sb = new StringBuilder();
		for (String part : parts) {
			if (part != null && !part.isBlank()) {
				if (!sb.isEmpty()) {
					sb.append(' ');
				}
				sb.append(part);
			}
		}
		return sb.toString();
	}

	/**
	 * 교차 검증(기존 활성 복용 약물 또는 신규 처방 후보) 대상 모델.
	 */
	public record CrossCheckCandidate(
			Long medicationId,
			String itemSeq,
			String displayName,
			String mainIngredient,
			DrugDurCache durCache,
			boolean existingMedication
	) {
	}
}
