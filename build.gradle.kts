// 약이음 백엔드 Gradle Kotlin DSL 빌드 스크립트이다.
// Spring Boot 4.1.2, Java 25 LTS toolchain 및 Checkstyle·JaCoCo 품질 검증 파이프라인을 구성한다.
plugins {
	java
	jacoco
	checkstyle
	id("org.springframework.boot") version "4.1.2"
	id("io.spring.dependency-management") version "1.1.7"
}

group = "com.yakieum"
version = "0.0.1-SNAPSHOT"

// 로컬·CI·Docker 환경의 JDK 편차를 차단하고 Virtual Threads 등 Java 25 기능을 일관되게 사용하도록 toolchain을 고정한다.
java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	// Spring Boot 핵심 웹·보안·데이터·메일·마이그레이션·관측성 스타터 의존성이다.
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-data-redis")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-mail")
	implementation("org.springframework.boot:spring-boot-starter-security")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("io.jsonwebtoken:jjwt-api:0.12.6")
	// VAPID 기반 Web Push 발송을 위해 web-push 본체와 HTTP 전송(httpclient), JWT 서명(jose4j), AES128GCM 암호화(bcprov)를 함께 구성한다.
	implementation("nl.martijndwars:web-push:5.1.2")
	implementation("org.apache.httpcomponents:httpclient:4.5.14")
	implementation("org.bitbucket.b_c:jose4j:0.9.6")
	implementation("org.bouncycastle:bcprov-jdk18on:1.80")
	// Cloudflare R2(S3 호환) 연동 시 무거운 Netty·Apache HTTP 클라이언트를 제외하고 경량 url-connection-client를 채택해 이미지 크기와 콜드 스타트 지연을 줄인다.
	implementation(platform("software.amazon.awssdk:bom:2.32.32"))
	implementation("software.amazon.awssdk:s3") {
		exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
		exclude(group = "software.amazon.awssdk", module = "apache-client")
	}
	implementation("software.amazon.awssdk:url-connection-client")
	compileOnly("org.projectlombok:lombok")
	developmentOnly("org.springframework.boot:spring-boot-devtools")
	runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.6")
	runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.6")
	runtimeOnly("io.micrometer:micrometer-registry-prometheus")
	runtimeOnly("org.flywaydb:flyway-database-postgresql")
	runtimeOnly("org.postgresql:postgresql")
	annotationProcessor("org.projectlombok:lombok")
	// 외부 DB·Redis 없이 테스트를 독립 실행할 수 있도록 Spring Boot 테스트 스타터와 인메모리 H2를 구성한다.
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-data-redis-test")
	testImplementation("org.springframework.boot:spring-boot-starter-security-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testCompileOnly("org.projectlombok:lombok")
	testRuntimeOnly("com.h2database:h2")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
	testAnnotationProcessor("org.projectlombok:lombok")
}

// OS 기본 인코딩과 무관하게 한글 주석·문자열이 깨지지 않도록 UTF-8 컴파일을 강제한다.
tasks.withType<JavaCompile> {
	options.encoding = "UTF-8"
}

// JUnit 5 플랫폼과 UTF-8 인코딩을 적용하고, 테스트 완료 후 커버리지 리포트 생성을 자동 연계한다.
tasks.withType<Test> {
	useJUnitPlatform()
	systemProperty("file.encoding", "UTF-8")
	testLogging {
		events("passed", "skipped", "failed")
		showStandardStreams = false
		exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
	}
	finalizedBy(tasks.jacocoTestReport)
}

jacoco {
	toolVersion = "0.8.14"
}

// CI 아티팩트 수집과 개발자 가독성 확보를 위해 JaCoCo XML·HTML 리포트를 함께 생성한다.
tasks.jacocoTestReport {
	dependsOn(tasks.test)
	reports {
		xml.required.set(true)
		html.required.set(true)
		csv.required.set(false)
	}
}

// 정적 분석 경고가 단 1건이라도 발생하면 빌드를 실패(maxWarnings = 0)시켜 코드 품질 게이트를 강제한다.
checkstyle {
	toolVersion = "10.26.1"
	configFile = file("config/checkstyle/checkstyle.xml")
	isIgnoreFailures = false
	maxWarnings = 0
}
