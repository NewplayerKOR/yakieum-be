package com.phillog.domain.drug.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.RelationshipType;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * DrugSafetyWarningEvaluator 단위 테스트.
 */
class DrugSafetyWarningEvaluatorTest {

	private final DrugSafetyWarningEvaluator evaluator = new DrugSafetyWarningEvaluator();

	@Test
	@DisplayName("만 65세 이상 고령자(SENIOR) 프로필이고 주의사항에 '고령자' 키워드가 있으면 AGE_CAUTION(SENIOR) 배지를 생성한다")
	void evaluatesSeniorAgeCautionAndAllergyKeywords() {
		DrugCache drugCache = DrugCache.builder()
				.itemSeq("200003092")
				.itemName("한미아스피린장용정100밀리그램")
				.atpnQesitm("아스피린천식 또는 경험자, 3세 이하의 유아, 고령자는 의사 또는 약사와 상의하십시오.")
				.intrcQesitm("이부프로펜, 나프록센 등 비스테로이드성 소염진통제와 병용 주의")
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		Profile seniorProfile = Profile.builder()
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.birthDate(LocalDate.now().minusYears(74))
				.allergyMemo("아스피린 과민증, 이부프로펜 발진 이력")
				.build();

		List<DrugWarningResponse> warnings = evaluator.evaluate(drugCache, seniorProfile);

		assertThat(warnings).hasSize(3);
		assertThat(warnings.get(0).type()).isEqualTo("AGE_CAUTION");
		assertThat(warnings.get(0).target()).isEqualTo("SENIOR");
		assertThat(warnings.get(1).type()).isEqualTo("ALLERGY_CONTRAINDICATION");
		assertThat(warnings.get(1).target()).isEqualTo("아스피린");
		assertThat(warnings.get(2).type()).isEqualTo("ALLERGY_CONTRAINDICATION");
		assertThat(warnings.get(2).target()).isEqualTo("이부프로펜");
	}

	@Test
	@DisplayName("만 12세 미만 소아(CHILD) 프로필이고 주의사항에 '유아' 또는 '소아' 키워드가 있으면 AGE_CAUTION(CHILD) 배지를 생성한다")
	void evaluatesChildAgeCaution() {
		DrugCache drugCache = DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람")
				.atpnQesitm("소아 및 고령자는 복용 전 의사 또는 약사와 상의할 것")
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		Profile childProfile = Profile.builder()
				.name("민준이")
				.relationship(RelationshipType.CHILD)
				.birthDate(LocalDate.now().minusYears(8))
				.build();

		List<DrugWarningResponse> warnings = evaluator.evaluate(drugCache, childProfile);

		assertThat(warnings).hasSize(1);
		assertThat(warnings.getFirst().type()).isEqualTo("AGE_CAUTION");
		assertThat(warnings.getFirst().target()).isEqualTo("CHILD");
	}

	@Test
	@DisplayName("일반 성인(ADULT) 프로필이고 알레르기 메모가 없으면 주의 배지가 생성되지 않는다")
	void returnsEmptyWarningsForGeneralAdultWithoutAllergyMatch() {
		DrugCache drugCache = DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람")
				.atpnQesitm("소아 및 고령자는 복용 전 의사 또는 약사와 상의할 것")
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		Profile adultProfile = Profile.builder()
				.name("홍길동")
				.relationship(RelationshipType.SELF)
				.birthDate(LocalDate.now().minusYears(35))
				.allergyMemo("페니실린 계열 항생제 발진")
				.build();

		List<DrugWarningResponse> warnings = evaluator.evaluate(drugCache, adultProfile);

		assertThat(warnings).isEmpty();
	}
}
