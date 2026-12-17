package com.yakieum.global.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import javax.crypto.SecretKey;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * JWT Access Token과 Refresh Token의 생성·파싱·유효성 검증을 담당한다.
 * 인증 서비스의 토큰 발급·Refresh Token Rotation, {@link JwtAuthenticationFilter}의 요청 검증,
 * {@link TokenRevocationService}의 단조 증가 타임스탬프 기준 무효화와 협력한다.
 */
@Slf4j
@Component
public class JwtTokenProvider {

	public static final String CLAIM_EMAIL = "email";
	public static final String CLAIM_TOKEN_TYPE = "type";
	public static final String CLAIM_ISSUED_AT_MS = "iat_ms";
	public static final String TOKEN_TYPE_ACCESS = "ACCESS";
	public static final String TOKEN_TYPE_REFRESH = "REFRESH";

	private final SecretKey secretKey;
	private final long accessExpirationMs;
	private final long refreshExpirationMs;
	// 표준 JWT iat 클레임은 초 단위 해상도만 가지므로 밀리초 단위 발급·무효화 순서를 보장하기 위해 단조 시계를 유지한다.
	private final AtomicLong lastTimestampMillis = new AtomicLong(0L);

	/**
	 * {@link JwtProperties}의 비밀키를 HMAC-SHA256 서명 키로 검증·초기화한다.
	 * 비밀키가 32바이트(256비트) 미만이면 JJWT {@code WeakKeyException}이 발생해 애플리케이션 기동 시점에 즉시 차단한다.
	 *
	 * @param jwtProperties JWT 서명 키 및 만료 시간 설정 프로퍼티
	 */
	public JwtTokenProvider(JwtProperties jwtProperties) {
		this.secretKey = Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
		this.accessExpirationMs = jwtProperties.accessExpirationMs();
		this.refreshExpirationMs = jwtProperties.refreshExpirationMs();
	}

	/**
	 * 동일 밀리초 내 연속 발급·무효화·재발급 경합을 방지하기 위한 단조 증가 epoch millis 타임스탬프를 반환한다.
	 * 비밀번호 변경 직후 무효화 시각과 새로 발급한 Access Token의 {@code iat_ms}가 같은 밀리초로 겹치는 문제를 막는다.
	 *
	 * @return 직전 반환값보다 항상 1ms 이상 큰 단조 증가 epoch millis
	 */
	public long nextTokenTimestampMillis() {
		return lastTimestampMillis.updateAndGet(prev -> Math.max(System.currentTimeMillis(), prev + 1L));
	}

	/**
	 * 회원 식별자, 이메일, 토큰 타입({@value #TOKEN_TYPE_ACCESS}), 밀리초 발급 시각({@value #CLAIM_ISSUED_AT_MS})을
	 * 담은 Access Token을 발급한다.
	 * {@code type} 클레임으로 Refresh Token과 용도를 분리해 토큰 오용을 방지한다.
	 *
	 * @param userId 회원 고유 식별자 (JWT {@code sub} 클레임에 기록)
	 * @param email  회원 로그인 이메일 ({@code email} 클레임에 기록)
	 * @return HMAC-SHA256으로 서명된 Compact JWS 문자열
	 */
	public String createAccessToken(Long userId, String email) {
		long issuedAtMs = nextTokenTimestampMillis();
		Date now = new Date(issuedAtMs);
		Date expiration = new Date(issuedAtMs + accessExpirationMs);

		return Jwts.builder()
				.subject(String.valueOf(userId))
				.claim(CLAIM_EMAIL, email)
				.claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
				.claim(CLAIM_ISSUED_AT_MS, issuedAtMs)
				.issuedAt(now)
				.expiration(expiration)
				.signWith(secretKey)
				.compact();
	}

	/**
	 * 회원 식별자, 고유 토큰 ID({@code jti}), 토큰 타입({@value #TOKEN_TYPE_REFRESH})을 담은 Refresh Token을 발급한다.
	 * 매 발급마다 UUID {@code jti}를 부여해 Refresh Token Rotation 시 토큰 고유성을 보장한다.
	 *
	 * @param userId 회원 고유 식별자 (JWT {@code sub} 클레임에 기록)
	 * @return HMAC-SHA256으로 서명된 Compact JWS 문자열
	 */
	public String createRefreshToken(Long userId) {
		Date now = new Date();
		Date expiration = new Date(now.getTime() + refreshExpirationMs);

		return Jwts.builder()
				.id(UUID.randomUUID().toString())
				.subject(String.valueOf(userId))
				.claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_REFRESH)
				.issuedAt(now)
				.expiration(expiration)
				.signWith(secretKey)
				.compact();
	}

	/**
	 * Access Token의 서명, 만료 여부 및 토큰 타입({@value #TOKEN_TYPE_ACCESS})을 검증한다.
	 * Refresh Token을 Bearer 헤더로 전달하는 토큰 혼용 시도를 거부한다.
	 *
	 * @param token 검증할 JWT 문자열 (null 또는 공백 시 {@code false} 반환)
	 * @return 유효한 Access Token이면 {@code true}, 아니면 {@code false}
	 */
	public boolean validateAccessToken(String token) {
		return validateTokenOfType(token, TOKEN_TYPE_ACCESS);
	}

	/**
	 * Refresh Token의 서명, 만료 여부 및 토큰 타입({@value #TOKEN_TYPE_REFRESH})을 검증한다.
	 * Access Token으로 토큰 재발급을 시도하는 오용을 차단한다.
	 *
	 * @param token 검증할 JWT 문자열 (null 또는 공백 시 {@code false} 반환)
	 * @return 유효한 Refresh Token이면 {@code true}, 아니면 {@code false}
	 */
	public boolean validateRefreshToken(String token) {
		return validateTokenOfType(token, TOKEN_TYPE_REFRESH);
	}

	/**
	 * 유효한 Access Token에서 {@code SecurityContext} 등록용 인증 주체({@link CustomUserPrincipal})를 추출한다.
	 *
	 * @param accessToken 서명·만료 검증을 통과한 Access Token 문자열
	 * @return {@code sub}(userId)와 {@code email} 클레임으로 구성한 {@link CustomUserPrincipal}
	 * @throws JwtException 서명 불일치·만료·손상된 토큰인 경우
	 */
	public CustomUserPrincipal getUserPrincipal(String accessToken) {
		Claims claims = parseClaims(accessToken);
		Long userId = Long.parseLong(claims.getSubject());
		String email = claims.get(CLAIM_EMAIL, String.class);
		return new CustomUserPrincipal(userId, email);
	}

	/**
	 * 유효한 토큰의 {@code sub} 클레임에서 회원 ID를 추출한다.
	 *
	 * @param token 서명·만료 검증을 통과한 JWT 문자열
	 * @return 회원 고유 식별자
	 * @throws JwtException 서명 불일치·만료·손상된 토큰인 경우
	 */
	public Long getUserId(String token) {
		Claims claims = parseClaims(token);
		return Long.parseLong(claims.getSubject());
	}

	/**
	 * 유효한 토큰의 발급 시각(epoch millis)을 반환한다.
	 * 밀리초 정밀도 비교를 위해 커스텀 {@value #CLAIM_ISSUED_AT_MS} 클레임을 우선 읽고,
	 * 해당 클레임이 없는 기존 토큰은 표준 {@code iat} 클레임으로 폴백한다.
	 *
	 * @param token 서명·만료 검증을 통과한 JWT 문자열
	 * @return 토큰 발급 시각(epoch millis), 두 클레임이 모두 없으면 {@code 0L}
	 * @throws JwtException 서명 불일치·만료·손상된 토큰인 경우
	 */
	public long getIssuedAtEpochMillis(String token) {
		Claims claims = parseClaims(token);
		Number iatMs = claims.get(CLAIM_ISSUED_AT_MS, Number.class);
		if (iatMs != null) {
			return iatMs.longValue();
		}
		Date issuedAt = claims.getIssuedAt();
		return issuedAt != null ? issuedAt.getTime() : 0L;
	}

	/**
	 * Access Token 만료 시간을 초 단위로 반환한다.
	 */
	public long getAccessExpirationSeconds() {
		return accessExpirationMs / 1000L;
	}

	/**
	 * Refresh Token 만료 시간을 초 단위로 반환한다.
	 */
	public long getRefreshExpirationSeconds() {
		return refreshExpirationMs / 1000L;
	}

	// 서명·만료 검증 실패나 기대 타입 불일치는 예외를 전파하지 않고 false로 통합 반환한다.
	private boolean validateTokenOfType(String token, String expectedType) {
		if (token == null || token.isBlank()) {
			return false;
		}
		try {
			Claims claims = parseClaims(token);
			String tokenType = claims.get(CLAIM_TOKEN_TYPE, String.class);
			return expectedType.equals(tokenType);
		} catch (JwtException | IllegalArgumentException ex) {
			log.debug("Invalid JWT token (expectedType={}): {}", expectedType, ex.getMessage());
			return false;
		}
	}

	private Claims parseClaims(String token) {
		return Jwts.parser()
				.verifyWith(secretKey)
				.build()
				.parseSignedClaims(token)
				.getPayload();
	}
}
