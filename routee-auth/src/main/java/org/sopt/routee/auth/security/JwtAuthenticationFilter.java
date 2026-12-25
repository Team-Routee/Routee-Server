package org.sopt.routee.auth.security;

import java.io.IOException;
import java.util.List;

import org.sopt.routee.auth.internal.exception.InvalidTokenException;
import org.sopt.routee.auth.internal.exception.TokenExpiredException;
import org.sopt.routee.auth.internal.jwt.JwtParser;
import org.sopt.routee.auth.internal.jwt.JwtValidator;
import org.sopt.routee.auth.internal.jwt.MemberIdLogContext;
import org.sopt.routee.auth.internal.jwt.TokenFailureReason;
import org.sopt.routee.auth.internal.repository.TokenBlacklistRepository;
import org.sopt.routee.auth.security.util.AuthWhiteList;
import org.sopt.routee.exception.BaseException;
import org.sopt.routee.member.api.type.MemberRole;
import org.sopt.routee.member.api.usecase.MemberUseCase;
import org.sopt.routee.util.TokenExtractor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	private final JwtValidator jwtValidator;
	private final JwtParser jwtParser;
	private final TokenBlacklistRepository tokenBlacklistRepository;
	private final MemberUseCase memberUseCase;
	private final MemberIdLogContext memberIdLogContext;
	private final HandlerExceptionResolver handlerExceptionResolver;

	public JwtAuthenticationFilter(
		JwtValidator jwtValidator,
		JwtParser jwtParser,
		TokenBlacklistRepository tokenBlacklistRepository,
		MemberUseCase memberUseCase,
		MemberIdLogContext memberIdLogContext,
		@Qualifier("handlerExceptionResolver")
		HandlerExceptionResolver handlerExceptionResolver
	) {
		this.jwtValidator = jwtValidator;
		this.jwtParser = jwtParser;
		this.tokenBlacklistRepository = tokenBlacklistRepository;
		this.memberUseCase = memberUseCase;
		this.memberIdLogContext = memberIdLogContext;
		this.handlerExceptionResolver = handlerExceptionResolver;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return AuthWhiteList.isPermitted(request);
	}

	@Override
	protected void doFilterInternal(
		HttpServletRequest request,
		HttpServletResponse response,
		FilterChain filterChain
	) throws ServletException, IOException {

		try {
			String accessToken = TokenExtractor.extract(request.getHeader(HttpHeaders.AUTHORIZATION));

			if (accessToken != null) {
				boolean blacklisted = tokenBlacklistRepository.isBlacklisted(accessToken);
				Claims claims = validate(accessToken, blacklisted);

				long memberId = jwtParser.extractMemberId(claims);
				memberIdLogContext.bind(memberId);
				rejectIfBlacklisted(blacklisted);

				MemberRole role = jwtParser.extractMemberRole(claims);

				if (!memberUseCase.existsById(memberId)) {
					log.info("Access token rejected. reason={}", TokenFailureReason.MEMBER_NOT_FOUND);
					throw new InvalidTokenException();
				}

				SecurityContextHolder.getContext().setAuthentication(
					new UsernamePasswordAuthenticationToken(
						memberId,
						null,
						List.of(new SimpleGrantedAuthority(role.name()))
					)
				);
			}
		} catch (BaseException e) {
			SecurityContextHolder.clearContext();
			handlerExceptionResolver.resolveException(request, response, null, e);
			return;
		}

		filterChain.doFilter(request, response);
	}

	private Claims validate(String accessToken, boolean blacklisted) {
		try {
			return jwtValidator.validate(accessToken);
		} catch (TokenExpiredException e) {
			e.memberId().ifPresent(memberIdLogContext::bindIfAbsent);
			rejectIfBlacklisted(blacklisted);
			log.info("JWT validation failed. reason={}", TokenFailureReason.EXPIRED);
			throw e;
		}
	}

	private void rejectIfBlacklisted(boolean blacklisted) {
		if (blacklisted) {
			log.info("Access token rejected. reason={}", TokenFailureReason.BLACKLISTED);
			throw new InvalidTokenException();
		}
	}
}
