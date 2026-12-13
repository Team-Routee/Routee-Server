package org.sopt.routee.auth.support;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import javax.crypto.SecretKey;

import org.sopt.routee.auth.internal.config.JwtProperties;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

public final class TestTokens {

	public static final String ISSUER = "routee-test";
	public static final SecretKey KEY = key("routee-test-secret-key-routee-test-secret-key");
	public static final SecretKey OTHER_KEY = key("another-secret-key-another-secret-key-12345");
	public static final JwtProperties PROPERTIES = new JwtProperties(
		"unused", ISSUER, Duration.ofMinutes(30).toMillis(), Duration.ofDays(14).toMillis());

	private TestTokens() {
	}

	public static String valid(long memberId, String type) {
		return token(KEY, ISSUER, String.valueOf(memberId), type, Instant.now().plusSeconds(600));
	}

	public static String expired(long memberId, String type) {
		return token(KEY, ISSUER, String.valueOf(memberId), type, Instant.now().minusSeconds(600));
	}

	public static String token(SecretKey key, String issuer, String subject, String type, Instant expiration) {
		return Jwts.builder()
			.subject(subject)
			.issuer(issuer)
			.claim("type", type)
			.claim("role", "ROLE_USER")
			.issuedAt(Date.from(expiration.minusSeconds(1800)))
			.expiration(Date.from(expiration))
			.signWith(key)
			.compact();
	}

	private static SecretKey key(String secret) {
		return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
	}
}
