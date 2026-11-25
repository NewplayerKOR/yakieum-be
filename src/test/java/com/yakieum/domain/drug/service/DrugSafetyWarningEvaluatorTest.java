package com.yakieum.domain.drug.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.yakieum.domain.drug.dto.DrugWarningResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.entity.DurContraindicatedTarget;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.RelationshipType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * DrugSafetyWarningEvaluator 단위 테스트 (DUR 7대 안전 규칙 및 상담 문구 검증 포함).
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
		assertThat(warnings.get(0).severity()).isEqualTo("WARNING");
		assertThat(warnings.get(0).source()).isEqualTo("LABEL_TEXT");
		assertThat(warnings.get(1).type()).isEqualTo("ALLERGY_CONTRAINDICATION");
		assertThat(warnings.get(1).target()).isEqualTo("아스피린");
		assertThat(warnings.get(2).type()).isEqualTo("ALLERGY_CONTRAINDICATION");
		assertThat(warnings.get(2).target()).isEqualTo("이부프로펜");
		assertThat(warnings).allSatisfy(w -> assertThat(w.message()).contains("담당 의사 또는 약사"));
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
		assertThat(warnings.getFirst().message()).contains("담당 의사 또는 약사");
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

	@Test
	@DisplayName("pregnantOrNursing=true 프로필에만 DUR 임부금기 DANGER 배지를 생성하고 false이면 노출하지 않는다")
	void evaluatesPregnancyTabooOnlyWhenProfileFlagIsTrue() {
		DrugCache drugCache = DrugCache.builder()
				.itemSeq("200001234")
				.itemName("리피토정10밀리그램")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		DrugDurCache durCache = DrugDurCache.builder()
				.itemSeq("200001234")
				.pregnancyTabooContent("1등급: 태아 기형 및 독성 유발 가능성으로 투여 금기")
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		Profile pregnantProfile = Profile.builder()
				.name("임부프로필")
				.relationship(RelationshipType.SELF)
				.birthDate(LocalDate.now().minusYears(30))
				.pregnantOrNursing(true)
				.build();

		Profile nonPregnantProfile = Profile.builder()
				.name("일반프로필")
				.relationship(RelationshipType.SELF)
				.birthDate(LocalDate.now().minusYears(30))
				.pregnantOrNursing(false)
				.build();

		List<DrugWarningResponse> pregnantWarnings = evaluator.evaluate(
				drugCache, durCache, pregnantProfile, List.of(), Map.of()
		);
		assertThat(pregnantWarnings).hasSize(1);
		assertThat(pregnantWarnings.getFirst().type()).isEqualTo("PREGNANCY_CONTRAINDICATION");
		assertThat(pregnantWarnings.getFirst().severity()).isEqualTo("DANGER");
		assertThat(pregnantWarnings.getFirst().source()).isEqualTo("DUR");
		assertThat(pregnantWarnings.getFirst().message()).contains("담당 의사 또는 약사");

		List<DrugWarningResponse> nonPregnantWarnings = evaluator.evaluate(
				drugCache, durCache, nonPregnantProfile, List.of(), Map.of()
		);
		assertThat(nonPregnantWarnings).isEmpty();
	}

	@Test
	@DisplayName("DUR 병용금기·효능군중복·서방정분할·용량/기간주의 및 주성분 알레르기 매칭을 모두 평가한다")
	void evaluatesAllDurAndCrossMedicationWarnings() {
		DrugCache targetDrug = DrugCache.builder()
				.itemSeq("200001234")
				.itemName("리피토서방정10밀리그램")
				.mainIngredient("아토르바스타틴칼슘, 아목시실린")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		DrugDurCache targetDur = DrugDurCache.builder()
				.itemSeq("200001234")
				.elderlyCautionContent("고령자 근육병증 위험 주의")
				.dosageCautionContent("1일 최대 80mg 초과 주의")
				.durationCautionContent("장기 투여 시 간기능 모니터링 필요")
				.splitCautionContent("서방정으로 쪼개거나 갈아서 복용 금지")
				.efficacyGroupCode("EFC-LIPID")
				.efficacyGroupName("고지혈증치료제")
				.contraindicatedItems(List.of(
						new DurContraindicatedTarget(
								"201900123",
								"스포라녹스캡슐",
								"I001",
								"이트라코나졸",
								"횡문근융해증 위험 증가",
								"병용금기"
						)
				))
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		DrugCache activeConflictDrug = DrugCache.builder()
				.itemSeq("201900123")
				.itemName("스포라녹스캡슐(이트라코나졸)")
				.mainIngredient("이트라코나졸")
				.build();
		DrugCache activeSameGroupDrug = DrugCache.builder()
				.itemSeq("200500999")
				.itemName("크레스토정10밀리그램")
				.mainIngredient("로수바스타틴")
				.build();

		Profile profile = Profile.builder()
				.name("아버지")
				.relationship(RelationshipType.PARENT)
				.birthDate(LocalDate.now().minusYears(70))
				.allergyMemo("아목시실린 발진 이력")
				.build();

		Medication activeMed1 = Medication.builder()
				.profile(profile)
				.drugCache(activeConflictDrug)
				.displayName("스포라녹스캡슐")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.CAPSULE)
				.active(true)
				.build();
		ReflectionTestUtils.setField(activeMed1, "id", 205L);

		Medication activeMed2 = Medication.builder()
				.profile(profile)
				.drugCache(activeSameGroupDrug)
				.displayName("크레스토정")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build();
		ReflectionTestUtils.setField(activeMed2, "id", 206L);

		DrugDurCache sameGroupDur = DrugDurCache.builder()
				.itemSeq("200500999")
				.efficacyGroupCode("EFC-LIPID")
				.efficacyGroupName("고지혈증치료제")
				.build();

		List<DrugWarningResponse> warnings = evaluator.evaluate(
				targetDrug,
				targetDur,
				profile,
				List.of(activeMed1, activeMed2),
				Map.of("200500999", sameGroupDur)
		);

		assertThat(warnings).extracting(DrugWarningResponse::type).containsExactlyInAnyOrder(
				"AGE_CAUTION",
				"CONCOMITANT_CONTRAINDICATION",
				"EFFICACY_DUPLICATION",
				"SPLIT_CAUTION",
				"DOSAGE_LIMIT",
				"DURATION_LIMIT",
				"ALLERGY_CONTRAINDICATION"
		);

		DrugWarningResponse concomitantWarning = warnings.stream()
				.filter(w -> "CONCOMITANT_CONTRAINDICATION".equals(w.type()))
				.findFirst()
				.orElseThrow();
		assertThat(concomitantWarning.severity()).isEqualTo("DANGER");
		assertThat(concomitantWarning.source()).isEqualTo("DUR");
		assertThat(concomitantWarning.conflictingMedicationId()).isEqualTo(205L);
		assertThat(concomitantWarning.conflictingItemSeq()).isEqualTo("201900123");
		assertThat(concomitantWarning.conflictingItemName()).isEqualTo("스포라녹스캡슐(이트라코나졸)");

		DrugWarningResponse dupWarning = warnings.stream()
				.filter(w -> "EFFICACY_DUPLICATION".equals(w.type()))
				.findFirst()
				.orElseThrow();
		assertThat(dupWarning.severity()).isEqualTo("WARNING");
		assertThat(dupWarning.conflictingMedicationId()).isEqualTo(206L);
		assertThat(dupWarning.conflictingItemSeq()).isEqualTo("200500999");

		assertThat(warnings).allSatisfy(w -> assertThat(w.message()).contains("담당 의사 또는 약사"));
	}
}
