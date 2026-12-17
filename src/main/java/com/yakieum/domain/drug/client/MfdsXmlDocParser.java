package com.yakieum.domain.drug.client;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * 식약처 의약품 제품 허가상세({@code EE_DOC_DATA}, {@code UD_DOC_DATA}, {@code NB_DOC_DATA}, {@code PN_DOC_DATA})의
 * XML {@code <DOC>} 본문을 가독성 있는 평문과 카테고리별 주의사항으로 정제하는 파서이다.
 * 외부 응답에 악성 XML이 혼입되는 상황을 대비해 {@code DOCTYPE} 사전 차단과
 * {@link DocumentBuilderFactory} XXE(외부 엔티티 주입) 방지 설정을 이중으로 적용한다.
 */
public final class MfdsXmlDocParser {

	// OWASP XXE 방지 권고에 따라 DOCTYPE 선언과 외부 엔티티·DTD 로딩을 차단하는 Xerces/SAX 피처 URI이다.
	private static final String XML_DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";
	private static final String XML_EXTERNAL_GENERAL_ENTITIES = "http://xml.org/sax/features/external-general-entities";
	private static final String XML_EXTERNAL_PARAMETER_ENTITIES = "http://xml.org/sax/features/external-parameter-entities";
	private static final String XML_LOAD_EXTERNAL_DTD = "http://apache.org/xml/features/nonvalidating/load-external-dtd";

	private MfdsXmlDocParser() {
	}

	/**
	 * 식약처 {@code <DOC>} XML(효능효과, 용법용량, 복약지도 등) 또는 HTML·평문 문자열에서 본문 텍스트를 추출한다.
	 * {@code DOCTYPE} 또는 {@code ENTITY} 선언이 포함된 악성 XML이거나 파싱에 실패하면
	 * 예외를 전파하지 않고 {@code null}을 반환한다.
	 *
	 * @param rawDocData 식약처 허가상세 응답의 원문 XML 또는 HTML·평문 문자열({@code null}·공백을 허용한다)
	 * @return 줄바꿈이 유지된 평문 텍스트(입력이 비어 있거나 XXE 의심·파싱 실패 시 {@code null}을 반환한다)
	 */
	public static String extractPlainText(String rawDocData) {
		if (rawDocData == null || rawDocData.isBlank()) {
			return null;
		}
		String trimmed = rawDocData.trim();
		// XML 파서 진입 전에 DOCTYPE/ENTITY 선언 문자열을 1차 차단한다.
		if (containsDoctype(trimmed)) {
			return null;
		}
		// <DOC> XML 형식이 아닌 일반 HTML·평문 응답은 HTML 정제기로 폴백한다.
		if (!looksLikeDocXml(trimmed)) {
			return MfdsEasyDrugClient.cleanHtmlText(trimmed);
		}
		try {
			Document document = parseSecureXml(trimmed);
			List<String> lines = new ArrayList<>();
			collectDocLines(document.getDocumentElement(), lines);
			if (lines.isEmpty()) {
				// 표준 SECTION/ARTICLE/PARAGRAPH 계층이 비어 있으면 루트 텍스트 전체를 폴백 추출한다.
				String fallback = MfdsEasyDrugClient.cleanHtmlText(document.getDocumentElement().getTextContent());
				return fallback;
			}
			return String.join("\n", lines);
		} catch (ParserConfigurationException | SAXException | IOException ex) {
			return null;
		}
	}

	/**
	 * {@code NB_DOC_DATA} XML을 {@code SECTION}·{@code ARTICLE} 제목 키워드 기준으로 분석해
	 * 경고·금기, 상호작용, 이상반응, 전체 주의사항 4개 영역으로 분리 추출한다.
	 * {@code <DOC>} XML이 아닌 HTML·평문 입력은 분류 없이 전체 주의사항에만 담아 반환하며,
	 * {@code DOCTYPE} 감지나 파싱 오류 시 빈 {@link NbDocSections}를 반환한다.
	 *
	 * @param rawNbDocData 식약처 {@code NB_DOC_DATA} 원문 XML 또는 평문 문자열({@code null}·공백을 허용한다)
	 * @return 카테고리별로 분리된 사용상의 주의사항 레코드
	 */
	public static NbDocSections extractNbSections(String rawNbDocData) {
		if (rawNbDocData == null || rawNbDocData.isBlank()) {
			return NbDocSections.empty();
		}
		String trimmed = rawNbDocData.trim();
		if (containsDoctype(trimmed)) {
			return NbDocSections.empty();
		}
		if (!looksLikeDocXml(trimmed)) {
			String plain = MfdsEasyDrugClient.cleanHtmlText(trimmed);
			return new NbDocSections(null, null, null, plain);
		}

		try {
			Document document = parseSecureXml(trimmed);
			List<String> warnings = new ArrayList<>();
			List<String> interactions = new ArrayList<>();
			List<String> sideEffects = new ArrayList<>();
			List<String> allLines = new ArrayList<>();

			Element root = document.getDocumentElement();
			NodeList children = root.getChildNodes();
			for (int i = 0; i < children.getLength(); i++) {
				Node child = children.item(i);
				if (child instanceof Element element) {
					processNbElement(element, "", warnings, interactions, sideEffects, allLines);
				}
			}

			if (allLines.isEmpty()) {
				String fallback = MfdsEasyDrugClient.cleanHtmlText(root.getTextContent());
				return new NbDocSections(null, null, null, fallback);
			}

			return new NbDocSections(
					joinOrNull(warnings),
					joinOrNull(interactions),
					joinOrNull(sideEffects),
					joinOrNull(allLines)
			);
		} catch (ParserConfigurationException | SAXException | IOException ex) {
			return NbDocSections.empty();
		}
	}

	// SECTION -> ARTICLE -> PARAGRAPH 계층을 재귀 순회하며, 자식 title이 비어 있으면 상위 parentTitle을 상속한다.
	private static void processNbElement(
			Element element,
			String parentTitle,
			List<String> warnings,
			List<String> interactions,
			List<String> sideEffects,
			List<String> allLines
	) {
		String tagName = element.getTagName();
		String title = element.getAttribute("title").trim();
		String effectiveTitle = title.isEmpty() ? parentTitle : title;

		if ("SECTION".equalsIgnoreCase(tagName)) {
			if (!title.isEmpty()) {
				allLines.add(title);
			}
			NodeList children = element.getChildNodes();
			boolean hasArticle = false;
			for (int i = 0; i < children.getLength(); i++) {
				Node child = children.item(i);
				if (child instanceof Element childEl) {
					if ("ARTICLE".equalsIgnoreCase(childEl.getTagName())) {
						hasArticle = true;
					}
					processNbElement(childEl, effectiveTitle, warnings, interactions, sideEffects, allLines);
				}
			}
			// ARTICLE 없이 SECTION 직속으로 PARAGRAPH만 배치된 비정형 문서도 카테고리 라우팅에서 누락하지 않는다.
			if (!hasArticle) {
				List<String> directLines = new ArrayList<>();
				collectDirectParagraphs(element, directLines);
				routeNbLines(effectiveTitle, directLines, warnings, interactions, sideEffects);
			}
			return;
		}

		if ("ARTICLE".equalsIgnoreCase(tagName)) {
			List<String> articleLines = new ArrayList<>();
			if (!title.isEmpty()) {
				articleLines.add(title);
				allLines.add(title);
			}
			// ARTICLE 자체 title은 이미 수집했으므로 skipSelfTitle=true로 중복 추가를 방지한다.
			collectDocLines(element, articleLines, true);
			collectDocLines(element, allLines, true);
			routeNbLines(effectiveTitle, articleLines, warnings, interactions, sideEffects);
			return;
		}

		if ("PARAGRAPH".equalsIgnoreCase(tagName)) {
			String text = normalizeParagraphText(element.getTextContent());
			if (text != null) {
				allLines.add(text);
				routeNbLines(effectiveTitle, List.of(text), warnings, interactions, sideEffects);
			}
		}
	}

	// 단일 항목 제목이 여러 안전성 키워드를 함께 포함할 수 있으므로 else if 대신 독립 조건으로 중복 분류를 허용한다.
	private static void routeNbLines(
			String title,
			List<String> lines,
			List<String> warnings,
			List<String> interactions,
			List<String> sideEffects
	) {
		if (lines.isEmpty() || title == null || title.isBlank()) {
			return;
		}
		String normalizedTitle = title.replace(" ", "");
		if (normalizedTitle.contains("경고")
				|| normalizedTitle.contains("금기")
				|| normalizedTitle.contains("투여하지말것")) {
			warnings.addAll(lines);
		}
		if (normalizedTitle.contains("상호작용") || normalizedTitle.contains("병용")) {
			interactions.addAll(lines);
		}
		if (normalizedTitle.contains("이상반응") || normalizedTitle.contains("부작용")) {
			sideEffects.addAll(lines);
		}
	}

	private static void collectDirectParagraphs(Element parent, List<String> lines) {
		NodeList children = parent.getChildNodes();
		for (int i = 0; i < children.getLength(); i++) {
			Node child = children.item(i);
			if (child instanceof Element childEl && "PARAGRAPH".equalsIgnoreCase(childEl.getTagName())) {
				String text = normalizeParagraphText(childEl.getTextContent());
				if (text != null) {
					lines.add(text);
				}
			}
		}
	}

	private static void collectDocLines(Element element, List<String> lines) {
		collectDocLines(element, lines, false);
	}

	private static void collectDocLines(Element element, List<String> lines, boolean skipSelfTitle) {
		if (!skipSelfTitle) {
			String title = element.getAttribute("title").trim();
			if (!title.isEmpty()) {
				lines.add(title);
			}
		}

		NodeList children = element.getChildNodes();
		for (int i = 0; i < children.getLength(); i++) {
			Node child = children.item(i);
			if (child instanceof Element childEl) {
				if ("PARAGRAPH".equalsIgnoreCase(childEl.getTagName())) {
					String text = normalizeParagraphText(childEl.getTextContent());
					if (text != null) {
						lines.add(text);
					}
				} else {
					collectDocLines(childEl, lines, false);
				}
			}
		}
	}

	private static String normalizeParagraphText(String rawText) {
		if (rawText == null || rawText.isBlank()) {
			return null;
		}
		return MfdsEasyDrugClient.cleanHtmlText(rawText);
	}

	private static boolean looksLikeDocXml(String trimmed) {
		return trimmed.startsWith("<") && (trimmed.contains("<DOC") || trimmed.contains("<doc") || trimmed.startsWith("<?xml"));
	}

	private static boolean containsDoctype(String trimmed) {
		String upper = trimmed.toUpperCase();
		return upper.contains("<!DOCTYPE") || upper.contains("<!ENTITY");
	}

	// DocumentBuilderFactory에 XXE, 외부 DTD SSRF, XInclude, 엔티티 확장 DoS 차단 피처를 일괄 적용한다.
	private static Document parseSecureXml(String xml)
			throws ParserConfigurationException, SAXException, IOException {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
		factory.setFeature(XML_DISALLOW_DOCTYPE, true);
		factory.setFeature(XML_EXTERNAL_GENERAL_ENTITIES, false);
		factory.setFeature(XML_EXTERNAL_PARAMETER_ENTITIES, false);
		factory.setFeature(XML_LOAD_EXTERNAL_DTD, false);
		factory.setXIncludeAware(false);
		factory.setExpandEntityReferences(false);

		DocumentBuilder builder = factory.newDocumentBuilder();
		// 기본 ErrorHandler가 손상된 XML 수신 시 System.err로 직접 로그를 출력하는 부수효과를 억제한다.
		builder.setErrorHandler(null);
		return builder.parse(new InputSource(new StringReader(xml)));
	}

	private static String joinOrNull(List<String> lines) {
		if (lines.isEmpty()) {
			return null;
		}
		return String.join("\n", lines);
	}

	/**
	 * {@code NB_DOC_DATA}에서 카테고리별로 분리 추출한 사용상의 주의사항 결과 레코드이다.
	 *
	 * @param warningText 경고·금기 항목 텍스트(해당 섹션이 없으면 {@code null}이다)
	 * @param interactionText 상호작용·병용 항목 텍스트(해당 섹션이 없으면 {@code null}이다)
	 * @param sideEffectText 이상반응·부작용 항목 텍스트(해당 섹션이 없으면 {@code null}이다)
	 * @param fullCautionText 전체 주의사항 원문 정제 텍스트(내용이 없으면 {@code null}이다)
	 */
	public record NbDocSections(
			String warningText,
			String interactionText,
			String sideEffectText,
			String fullCautionText
	) {

		public static NbDocSections empty() {
			return new NbDocSections(null, null, null, null);
		}
	}
}
