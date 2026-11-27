package com.yakieum.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cloud Run 볼륨 마운트(/secrets/.env[.properties]) 키 브리지 누락 재발을 차단하기 위해
 * .env.prod.example의 모든 활성·주석 키가 application.yaml에 ${KEY...}로 참조되는지 검증하는 정합성 테스트.
 */
class EnvProdExampleBindingConsistencyTest {

	private static final Set<String> OS_ONLY_ENV_KEYS = Set.of("SPRING_PROFILES_ACTIVE");
	private static final Pattern ENV_KEY_LINE_PATTERN =
			Pattern.compile("^\\s*(?:#\\s*)?([A-Z][A-Z0-9_]+)\\s*=.*$");
	private static final Pattern ACTIVE_KEY_VALUE_PATTERN =
			Pattern.compile("^\\s*([A-Z][A-Z0-9_]+)\\s*=(.*)$");
	private static final Pattern YAML_PLACEHOLDER_PATTERN =
			Pattern.compile("\\$\\{([A-Za-z0-9_]+)(?:[:}])");

	@Test
	@DisplayName(".env.prod.example의 모든 활성·주석 키(SPRING_PROFILES_ACTIVE 제외)는 application.yaml에서 ${KEY...}로 브리지 참조된다")
	void allEnvProdExampleKeysAreBridgedInApplicationYaml() throws Exception {
		Path envProdExamplePath = Path.of(".env.prod.example");
		Path applicationYamlPath = Path.of("src/main/resources/application.yaml");

		assertThat(envProdExamplePath).exists();
		assertThat(applicationYamlPath).exists();

		List<String> envLines = Files.readAllLines(envProdExamplePath, StandardCharsets.UTF_8);
		String yamlContent = Files.readString(applicationYamlPath, StandardCharsets.UTF_8);

		Set<String> envKeys = new LinkedHashSet<>();
		for (String line : envLines) {
			Matcher matcher = ENV_KEY_LINE_PATTERN.matcher(line);
			if (matcher.matches()) {
				envKeys.add(matcher.group(1));
			}
		}

		Set<String> yamlPlaceholders = new LinkedHashSet<>();
		Matcher placeholderMatcher = YAML_PLACEHOLDER_PATTERN.matcher(yamlContent);
		while (placeholderMatcher.find()) {
			yamlPlaceholders.add(placeholderMatcher.group(1));
		}

		assertThat(envKeys).hasSizeGreaterThanOrEqualTo(70);

		List<String> missingBridges = envKeys.stream()
				.filter(key -> !OS_ONLY_ENV_KEYS.contains(key))
				.filter(key -> !yamlPlaceholders.contains(key))
				.toList();

		assertThat(missingBridges)
				.as(".env.prod.example 키 중 application.yaml에 ${KEY...} 브리지가 누락된 항목이 없어야 한다")
				.isEmpty();
	}

	@Test
	@DisplayName(".env.prod.example의 활성 키 값에는 ISO-8859-1 .properties 로딩 시 깨질 수 있는 비-ASCII 문자가 포함되지 않는다")
	void activeEnvProdExampleValuesContainOnlyAsciiToPreventPropertiesMojibake() throws Exception {
		Path envProdExamplePath = Path.of(".env.prod.example");
		List<String> envLines = Files.readAllLines(envProdExamplePath, StandardCharsets.UTF_8);

		List<String> nonAsciiActiveKeys = envLines.stream()
				.map(ACTIVE_KEY_VALUE_PATTERN::matcher)
				.filter(Matcher::matches)
				.filter(matcher -> !StandardCharsets.US_ASCII.newEncoder().canEncode(matcher.group(2)))
				.map(matcher -> matcher.group(1))
				.toList();

		assertThat(nonAsciiActiveKeys)
				.as(".properties(ISO-8859-1) 로딩 시 깨짐 방지를 위해 .env.prod.example 활성 키 값에 비-ASCII 문자가 없어야 한다")
				.isEmpty();
	}
}
