package org.sopt.routee.auth.internal.jwt;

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
	private final MemberIdLogContext memberIdLogContext;

	public Claims validate(String token) {
		try {
			return Jwts.parser()
				.verifyWith(jwtSecretKey)
				.requireIssuer(jwtProperties.issuer())
				.build()
				.parseSignedClaims(token)
				.getPayload();
		} catch (ExpiredJwtException e) {
			memberIdLogContext.bindExpired(e.getClaims());
			log.info("JWT validation failed. reason={}", TokenFailureReason.EXPIRED);
			throw new TokenExpiredException();
		} catch (JwtException e) {
			log.info("JWT validation failed. reason={}", classify(e));
			throw new InvalidTokenException();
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
