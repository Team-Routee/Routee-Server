package org.sopt.routee.auth.internal.service;

import java.time.Duration;
import java.time.Instant;

import org.sopt.routee.auth.internal.config.JwtProperties;
import org.sopt.routee.auth.internal.repository.RefreshTokenRepository;
import org.sopt.routee.auth.internal.repository.TokenBlacklistRepository;
import org.sopt.routee.auth.internal.service.dto.command.LoginCommand;
import org.sopt.routee.auth.internal.exception.InvalidTokenException;
import org.sopt.routee.auth.internal.exception.TokenExpiredException;
import org.sopt.routee.auth.internal.jwt.JwtParser;
import org.sopt.routee.auth.internal.jwt.JwtProvider;
import org.sopt.routee.auth.internal.jwt.JwtValidator;
import org.sopt.routee.auth.internal.jwt.MemberIdLogContext;
import org.sopt.routee.auth.internal.jwt.TokenFailureReason;
import org.sopt.routee.auth.internal.jwt.TokenType;
import org.sopt.routee.auth.internal.service.dto.result.TokenResult;
import org.sopt.routee.external.api.port.OidcVerifyPort;
import org.sopt.routee.member.api.result.TokenClaimsResult;
import org.sopt.routee.member.api.usecase.MemberUseCase;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

	private static final String TOKEN_PREFIX = "Bearer";

	private final OidcVerifyPort oidcVerifyPort;
	private final MemberUseCase memberUseCase;
	private final JwtProvider jwtProvider;
	private final JwtValidator jwtValidator;
	private final JwtParser jwtParser;
	private final JwtProperties jwtProperties;
	private final RefreshTokenRepository refreshTokenRepository;
	private final TokenBlacklistRepository tokenBlacklistRepository;
	private final MemberIdLogContext memberIdLogContext;

	public TokenResult login(LoginCommand command) {
		String oauthId = oidcVerifyPort.extractSubject(command.provider(), command.idToken());

		TokenClaimsResult tokenClaims =
			memberUseCase.getTokenResult(oauthId, command.provider(), command.authorizationCode());
		memberIdLogContext.bind(tokenClaims.memberId());

		TokenResult tokenResult = issueTokenPair(tokenClaims.memberId(), tokenClaims.memberRole());
		log.info("Login succeeded. memberId={}, provider={}", tokenClaims.memberId(), command.provider());

		return tokenResult;
	}

	public TokenResult reissue(String refreshToken) {
		Claims claims = validate(refreshToken);
		long memberId = jwtParser.extractMemberId(claims);
		memberIdLogContext.bind(memberId);

		if (jwtParser.extractTokenType(claims) != TokenType.REFRESH) {
			log.info("Token reissue rejected. reason={}", TokenFailureReason.NOT_REFRESH_TOKEN);
			throw new InvalidTokenException();
		}

		if (!refreshTokenRepository.deleteIfExists(refreshToken)) {
			log.info("Token reissue rejected. reason={}", TokenFailureReason.REFRESH_TOKEN_NOT_FOUND);
			throw new InvalidTokenException();
		}

		TokenResult tokenResult = issueTokenPair(memberId, jwtParser.extractMemberRole(claims).name());
		log.info("Token reissue succeeded. memberId={}", memberId);

		return tokenResult;
	}

	public void logout(String accessToken, String refreshToken) {
		Claims accessClaims = validate(accessToken);
		Claims refreshClaims = validate(refreshToken);

		if (jwtParser.extractTokenType(refreshClaims) != TokenType.REFRESH) {
			throw new InvalidTokenException();
		}

		Long memberId = jwtParser.extractMemberId(accessClaims);
		if (!memberId.equals(jwtParser.extractMemberId(refreshClaims))) {
			throw new InvalidTokenException();
		}

		Duration ttl = Duration.between(Instant.now(), jwtParser.extractExpiration(accessClaims));

		tokenBlacklistRepository.blacklist(accessToken, ttl);
		refreshTokenRepository.deleteByToken(refreshToken);

		log.info("Logout succeeded. memberId={}", memberId);
	}

	public void revokeTokens(String accessTokenHash, String refreshTokenHash) {
		Duration ttl = Duration.ofMillis(jwtProperties.accessTokenExpiryMs());

		tokenBlacklistRepository.blacklistHash(accessTokenHash, ttl);
		refreshTokenRepository.deleteHash(refreshTokenHash);
	}

	private Claims validate(String token) {
		try {
			return jwtValidator.validate(token);
		} catch (TokenExpiredException e) {
			e.memberId().ifPresent(memberIdLogContext::bindIfAbsent);
			log.info("JWT validation failed. reason={}", TokenFailureReason.EXPIRED);
			throw e;
		}
	}

	private TokenResult issueTokenPair(long memberId, String memberRole) {
		String accessToken = jwtProvider.issueAccessToken(memberId, memberRole);
		String refreshToken = jwtProvider.issueRefreshToken(memberId, memberRole);

		refreshTokenRepository.save(refreshToken, Duration.ofMillis(jwtProperties.refreshTokenExpiryMs()));

		return new TokenResult(accessToken, refreshToken, TOKEN_PREFIX);
	}
}
