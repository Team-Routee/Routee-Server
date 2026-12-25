package org.sopt.routee.auth.internal.jwt;

import java.util.Optional;

import javax.crypto.SecretKey;

import org.sopt.routee.auth.internal.config.JwtProperties;
import org.sopt.routee.auth.internal.exception.InvalidTokenException;
import org.sopt.routee.auth.internal.exception.TokenExpiredException;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.ClaimJwtException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.SignatureException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtValidator {

	private final SecretKey jwtSecretKey;
	private final JwtProperties jwtProperties;
	private final JwtParser jwtParser;

	public Claims validate(String token) {
		try {
			return Jwts.parser()
				.verifyWith(jwtSecretKey)
				.requireIssuer(jwtProperties.issuer())
				.build()
				.parseSignedClaims(token)
				.getPayload();
		} catch (ExpiredJwtException e) {
			throw extractExpiredMemberId(e.getClaims())
				.map(TokenExpiredException::new)
				.orElseGet(TokenExpiredException::new);
		} catch (JwtException e) {
			log.info("JWT validation failed. reason={}", classify(e));
			throw new InvalidTokenException();
		}
	}

	private Optional<Long> extractExpiredMemberId(Claims claims) {
		if (!jwtProperties.issuer().equals(claims.getIssuer())) {
			return Optional.empty();
		}
		try {
			return Optional.of(jwtParser.extractMemberId(claims));
		} catch (NumberFormatException e) {
			// 로그용 추출 실패가 응답에 영향을 주지 않도록 무시
			return Optional.empty();
		}
	}

	private TokenFailureReason classify(JwtException e) {
		return switch (e) {
			case SignatureException _ -> TokenFailureReason.INVALID_SIGNATURE;
			case MalformedJwtException _ -> TokenFailureReason.MALFORMED;
			case UnsupportedJwtException _ -> TokenFailureReason.UNSUPPORTED;
			case ClaimJwtException _ -> TokenFailureReason.INVALID_CLAIM;
			default -> TokenFailureReason.UNCLASSIFIED;
		};
	}
}
