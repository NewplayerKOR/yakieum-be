package com.yakieum.domain.drug.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.yakieum.domain.drug.client.MfdsXmlDocParser.NbDocSections;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * MfdsXmlDocParser XXE 차단 및 식약처 XML &lt;DOC&gt; 섹션 분리 추출 단위 테스트.
 */
class MfdsXmlDocParserTest {

	@Test
	@DisplayName("EE_DOC_DATA/UD_DOC_DATA XML 문서를 정제된 평문 텍스트로 추출한다")
	void extractPlainTextParsesDocXml() {
		String eeDocXml = """
				<DOC title="효능효과" type="EE">
				  <SECTION title="효능효과">
				    <ARTICLE title="1. 주효능·효과">
				      <PARAGRAPH>고혈압, 협심증 치료에 사용한다.</PARAGRAPH>
				    </ARTICLE>
				  </SECTION>
				</DOC>
				""";

		String text = MfdsXmlDocParser.extractPlainText(eeDocXml);

		assertThat(text).contains("효능효과");
		assertThat(text).contains("1. 주효능·효과");
		assertThat(text).contains("고혈압, 협심증 치료에 사용한다.");
	}

	@Test
	@DisplayName("NB_DOC_DATA에서 경고/금기, 상호작용, 이상반응 섹션을 분리 추출한다")
	void extractNbSectionsSeparatesWarningInteractionAndSideEffects() {
		String nbDocXml = """
				<DOC title="사용상의 주의사항" type="NB">
				  <SECTION title="사용상의 주의사항">
				    <ARTICLE title="1. 경고">
				      <PARAGRAPH>임부에게 투여 시 태아 독성 위험이 있다.</PARAGRAPH>
				    </ARTICLE>
				    <ARTICLE title="2. 다음 환자에는 투여하지 말 것">
				      <PARAGRAPH>이 약 성분에 과민증 병력이 있는 환자</PARAGRAPH>
				    </ARTICLE>
				    <ARTICLE title="5. 상호작용">
				      <PARAGRAPH>와파린과 병용 시 출혈 위험이 증가할 수 있다.</PARAGRAPH>
				    </ARTICLE>
				    <ARTICLE title="6. 이상반응">
				      <PARAGRAPH>어지러움, 두통, 발진이 나타날 수 있다.</PARAGRAPH>
				    </ARTICLE>
				  </SECTION>
				</DOC>
				""";

		NbDocSections sections = MfdsXmlDocParser.extractNbSections(nbDocXml);

		assertThat(sections.warningText())
				.contains("임부에게 투여 시 태아 독성 위험이 있다.")
				.contains("과민증 병력이 있는 환자");
		assertThat(sections.interactionText()).contains("와파린과 병용 시 출혈 위험");
		assertThat(sections.sideEffectText()).contains("어지러움, 두통, 발진");
		assertThat(sections.fullCautionText())
				.contains("1. 경고")
				.contains("5. 상호작용")
				.contains("6. 이상반응");
	}

	@Test
	@DisplayName("DOCTYPE 및 XXE 엔티티가 포함된 악성 XML 입력은 차단하여 null 또는 빈 섹션을 반환한다")
	void blocksXxeAndDoctypePayloads() {
		String xxeXml = """
				<?xml version="1.0" encoding="UTF-8"?>
				<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
				<DOC><SECTION><ARTICLE><PARAGRAPH>&xxe;</PARAGRAPH></ARTICLE></SECTION></DOC>
				""";

		assertThat(MfdsXmlDocParser.extractPlainText(xxeXml)).isNull();
		NbDocSections sections = MfdsXmlDocParser.extractNbSections(xxeXml);
		assertThat(sections.warningText()).isNull();
		assertThat(sections.fullCautionText()).isNull();
	}
}
