package org.sopt.routee.auth.internal.jwt;

import java.util.Optional;

import javax.crypto.SecretKey;

import org.slf4j.MDC;
import org.sopt.routee.auth.internal.config.JwtProperties;
import org.sopt.routee.logging.MdcKeys;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class MemberIdLogContext {

	private final SecretKey jwtSecretKey;
	private final JwtProperties jwtProperties;
	private final JwtParser jwtParser;

	public void bind(long memberId) {
		MDC.put(MdcKeys.MEMBER_ID.getKey(), String.valueOf(memberId));
	}

	public void bindVerified(Claims claims) {
		extractMemberId(claims).ifPresent(this::bind);
	}

	public void bindFromToken(String token) {
		try {
			Claims claims = Jwts.parser()
				.verifyWith(jwtSecretKey)
				.requireIssuer(jwtProperties.issuer())
				.build()
				.parseSignedClaims(token)
				.getPayload();
			extractMemberId(claims).ifPresent(this::bindIfAbsent);
		} catch (ExpiredJwtException e) {
			bindExpired(e.getClaims());
		} catch (JwtException | IllegalArgumentException e) {
			// 로그용 추출 실패가 응답에 영향을 주지 않도록 무시
		}
	}

	void bindExpired(Claims claims) {
		if (jwtProperties.issuer().equals(claims.getIssuer())) {
			extractMemberId(claims).ifPresent(this::bindIfAbsent);
		}
	}

	private void bindIfAbsent(long memberId) {
		if (MDC.get(MdcKeys.MEMBER_ID.getKey()) == null) {
			bind(memberId);
		}
	}

	private Optional<Long> extractMemberId(Claims claims) {
		try {
			return Optional.of(jwtParser.extractMemberId(claims));
		} catch (NumberFormatException e) {
			return Optional.empty();
		}
	}
}
