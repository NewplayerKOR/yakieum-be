package com.phillog.global.security;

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
 * JWT Access Token 및 Refresh Token 생성·파싱·유효성 검증을 담당하는 컴포넌트.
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
	private final AtomicLong lastTimestampMillis = new AtomicLong(0L);

	public JwtTokenProvider(JwtProperties jwtProperties) {
		this.secretKey = Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
		this.accessExpirationMs = jwtProperties.accessExpirationMs();
		this.refreshExpirationMs = jwtProperties.refreshExpirationMs();
	}

	/**
	 * 동일 밀리초 내 연속 발급·무효화·재발급 경합을 방지하기 위한 단조 증가 epoch millis 타임스탬프를 반환한다.
	 */
	public long nextTokenTimestampMillis() {
		return lastTimestampMillis.updateAndGet(prev -> Math.max(System.currentTimeMillis(), prev + 1L));
	}

	/**
	 * 회원 식별자와 이메일 정보를 포함한 Access Token을 발급한다.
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
	 * 회원 식별자와 고유 토큰 ID(jti)를 포함한 Refresh Token을 발급한다.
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
	 * Access Token의 서명, 만료 여부 및 토큰 타입(ACCESS)을 검증한다.
	 */
	public boolean validateAccessToken(String token) {
		return validateTokenOfType(token, TOKEN_TYPE_ACCESS);
	}

	/**
	 * Refresh Token의 서명, 만료 여부 및 토큰 타입(REFRESH)을 검증한다.
	 */
	public boolean validateRefreshToken(String token) {
		return validateTokenOfType(token, TOKEN_TYPE_REFRESH);
	}

	/**
	 * 유효한 Access Token에서 인증 주체(CustomUserPrincipal)를 추출한다.
	 */
	public CustomUserPrincipal getUserPrincipal(String accessToken) {
		Claims claims = parseClaims(accessToken);
		Long userId = Long.parseLong(claims.getSubject());
		String email = claims.get(CLAIM_EMAIL, String.class);
		return new CustomUserPrincipal(userId, email);
	}

	/**
	 * 유효한 토큰에서 회원 ID(subject)를 추출한다.
	 */
	public Long getUserId(String token) {
		Claims claims = parseClaims(token);
		return Long.parseLong(claims.getSubject());
	}

	/**
	 * 유효한 토큰의 발급 시각(epoch millis)을 반환한다(iat_ms 커스텀 클레임 우선, 미존재 시 표준 iat 폴백).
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
	 * Access Token 만료 시간을 초(second) 단위로 반환한다.
	 */
	public long getAccessExpirationSeconds() {
		return accessExpirationMs / 1000L;
	}

	/**
	 * Refresh Token 만료 시간을 초(second) 단위로 반환한다.
	 */
	public long getRefreshExpirationSeconds() {
		return refreshExpirationMs / 1000L;
	}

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
