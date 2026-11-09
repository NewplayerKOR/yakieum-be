package com.phillog.domain.drug.service;

import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.profile.entity.AgeGroupWarningTarget;
import com.phillog.domain.profile.entity.Profile;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 복용 대상자 프로필(연령대, 알레르기·기저질환 메모)과 의약품 주의사항·상호작용을 대조하여
 * 맞춤형 주의 배지(warnings)를 생성하는 평가 컴포넌트 (SRS.md 5.6절, API_SPEC.md 6.2절).
 */
@Component
public class DrugSafetyWarningEvaluator {

	public static final String WARNING_TYPE_AGE_CAUTION = "AGE_CAUTION";
	public static final String WARNING_TYPE_ALLERGY = "ALLERGY_CONTRAINDICATION";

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
	 * 의약품 캐시 정보와 대상 프로필을 대조하여 맞춤형 주의 배지 목록을 반환한다.
	 */
	public List<DrugWarningResponse> evaluate(DrugCache drugCache, Profile profile) {
		if (drugCache == null || profile == null) {
			return List.of();
		}

		List<DrugWarningResponse> warnings = new ArrayList<>();
		evaluateAgeCaution(drugCache, profile, warnings);
		evaluateAllergyAndConditionKeywords(drugCache, profile, warnings);
		return warnings;
	}

	private void evaluateAgeCaution(
			DrugCache drugCache,
			Profile profile,
			List<DrugWarningResponse> warnings
	) {
		AgeGroupWarningTarget ageTarget = AgeGroupWarningTarget.fromBirthDate(
				profile.getBirthDate(),
				LocalDate.now()
		);
		String cautionText = joinTexts(drugCache.getAtpnWarnQesitm(), drugCache.getAtpnQesitm());
		if (cautionText.isEmpty()) {
			return;
		}

		if (ageTarget == AgeGroupWarningTarget.CHILD && containsAny(cautionText, CHILD_KEYWORDS)) {
			warnings.add(new DrugWarningResponse(
					WARNING_TYPE_AGE_CAUTION,
					AgeGroupWarningTarget.CHILD.name(),
					"소아(만 12세 미만) 복용 시 주의사항이 포함된 의약품입니다."
			));
		} else if (ageTarget == AgeGroupWarningTarget.SENIOR && containsAny(cautionText, SENIOR_KEYWORDS)) {
			warnings.add(new DrugWarningResponse(
					WARNING_TYPE_AGE_CAUTION,
					AgeGroupWarningTarget.SENIOR.name(),
					"고령자(만 65세 이상) 복용 시 주의사항이 포함된 의약품입니다."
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
				drugCache.getIntrcQesitm()
		).toLowerCase(Locale.ROOT);

		if (fullSafetyText.isEmpty()) {
			return;
		}

		Set<String> keywords = extractKeywords(allergyMemo);
		for (String keyword : keywords) {
			if (fullSafetyText.contains(keyword.toLowerCase(Locale.ROOT))) {
				warnings.add(new DrugWarningResponse(
						WARNING_TYPE_ALLERGY,
						keyword,
						"프로필 알레르기·기저질환 메모('" + keyword + "')와 관련된 주의사항이 포함되어 있습니다."
				));
			}
		}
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
}
