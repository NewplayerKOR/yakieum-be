package com.phillog.domain.drug.client;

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
 * 식약처 의약품 제품 허가상세(EE_DOC_DATA, UD_DOC_DATA, NB_DOC_DATA, PN_DOC_DATA) XML &lt;DOC&gt; 정제 파서.
 * XXE(External Entity) 주입 공격을 차단하기 위해 DOCTYPE 및 외부 엔티티 참조를 비활성화한다.
 */
public final class MfdsXmlDocParser {

	private static final String XML_DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";
	private static final String XML_EXTERNAL_GENERAL_ENTITIES = "http://xml.org/sax/features/external-general-entities";
	private static final String XML_EXTERNAL_PARAMETER_ENTITIES = "http://xml.org/sax/features/external-parameter-entities";
	private static final String XML_LOAD_EXTERNAL_DTD = "http://apache.org/xml/features/nonvalidating/load-external-dtd";

	private MfdsXmlDocParser() {
	}

	/**
	 * 식약처 &lt;DOC&gt; XML 또는 HTML/평문 문자열에서 가독성 있는 본문 텍스트를 추출한다.
	 * DOCTYPE/XXE가 포함된 악성 XML은 파싱을 차단하고 null을 반환한다.
	 */
	public static String extractPlainText(String rawDocData) {
		if (rawDocData == null || rawDocData.isBlank()) {
			return null;
		}
		String trimmed = rawDocData.trim();
		if (containsDoctype(trimmed)) {
			return null;
		}
		if (!looksLikeDocXml(trimmed)) {
			return MfdsEasyDrugClient.cleanHtmlText(trimmed);
		}
		try {
			Document document = parseSecureXml(trimmed);
			List<String> lines = new ArrayList<>();
			collectDocLines(document.getDocumentElement(), lines);
			if (lines.isEmpty()) {
				String fallback = MfdsEasyDrugClient.cleanHtmlText(document.getDocumentElement().getTextContent());
				return fallback;
			}
			return String.join("\n", lines);
		} catch (ParserConfigurationException | SAXException | IOException ex) {
			return null;
		}
	}

	/**
	 * NB_DOC_DATA XML을 섹션/항목 제목 기준으로 분석해 경고·금기, 상호작용, 이상반응, 전체 주의사항을 분리 추출한다.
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
	 * NB_DOC_DATA 섹션별 분리 추출 결과.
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
