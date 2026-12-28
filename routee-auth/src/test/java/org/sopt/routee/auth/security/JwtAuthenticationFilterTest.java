package org.sopt.routee.auth.security;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.sopt.routee.auth.support.TestTokens.*;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.sopt.routee.auth.internal.exception.InvalidTokenException;
import org.sopt.routee.auth.internal.exception.TokenExpiredException;
import org.sopt.routee.auth.internal.jwt.JwtParser;
import org.sopt.routee.auth.internal.jwt.JwtValidator;
import org.sopt.routee.auth.internal.jwt.MemberIdLogContext;
import org.sopt.routee.auth.internal.repository.TokenBlacklistRepository;
import org.sopt.routee.member.api.usecase.MemberUseCase;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerExceptionResolver;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class JwtAuthenticationFilterTest {

	private static final long MEMBER_ID = 7L;

	@Mock
	private TokenBlacklistRepository tokenBlacklistRepository;

	@Mock
	private MemberUseCase memberUseCase;

	@Mock
	private HandlerExceptionResolver handlerExceptionResolver;

	private final Map<String, String> mdcAtResolve = new HashMap<>();
	private final Exception[] resolvedException = new Exception[1];

	private JwtValidator jwtValidator;
	private JwtAuthenticationFilter filter;
	private MockFilterChain chain;

	@BeforeEach
	void setUp() {
		JwtParser jwtParser = new JwtParser();
		MemberIdLogContext memberIdLogContext = new MemberIdLogContext();
		jwtValidator = spy(new JwtValidator(KEY, PROPERTIES, jwtParser));
		filter = new JwtAuthenticationFilter(
			jwtValidator,
			jwtParser,
			tokenBlacklistRepository,
			memberUseCase,
			memberIdLogContext,
			handlerExceptionResolver
		);
		chain = new MockFilterChain();

		lenient().when(handlerExceptionResolver.resolveException(any(), any(), any(), any())).thenAnswer(invocation -> {
			Map<String, String> context = MDC.getCopyOfContextMap();
			if (context != null) {
				mdcAtResolve.putAll(context);
			}
			resolvedException[0] = invocation.getArgument(3);
			return null;
		});
	}

	@AfterEach
	void tearDown() {
		MDC.clear();
		SecurityContextHolder.clearContext();
	}

	@Test
	@DisplayName("정상 토큰이면 인증 정보를 설정하고 MDC에 memberId를 기록한다")
	void validToken() throws Exception {
		when(memberUseCase.existsById(MEMBER_ID)).thenReturn(true);

		filter.doFilter(request(valid(MEMBER_ID, "access")), new MockHttpServletResponse(), chain);

		assertThat(chain.getRequest()).isNotNull();
		assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal()).isEqualTo(MEMBER_ID);
		assertThat(MDC.get("memberId")).isEqualTo(String.valueOf(MEMBER_ID));
		verifyNoInteractions(handlerExceptionResolver);
	}

	@Test
	@DisplayName("만료 토큰이면 기존처럼 TOKEN_EXPIRED로 위임하고, 예외 처리 시점 MDC에 memberId가 있다")
	void expiredToken(CapturedOutput output) throws Exception {
		filter.doFilter(request(expired(MEMBER_ID, "access")), new MockHttpServletResponse(), chain);

		assertThat(resolvedException[0]).isInstanceOf(TokenExpiredException.class);
		assertThat(mdcAtResolve).containsEntry("memberId", String.valueOf(MEMBER_ID));
		assertThat(chain.getRequest()).isNull();
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
		assertThat(output).contains("reason=EXPIRED").doesNotContain("reason=BLACKLISTED");
	}

	@Test
	@DisplayName("블랙리스트 토큰이면 INVALID_TOKEN으로 위임하고 memberId와 원인을 기록한다")
	void blacklistedToken(CapturedOutput output) throws Exception {
		String token = valid(MEMBER_ID, "access");
		when(tokenBlacklistRepository.isBlacklisted(token)).thenReturn(true);

		filter.doFilter(request(token), new MockHttpServletResponse(), chain);

		assertThat(resolvedException[0]).isInstanceOf(InvalidTokenException.class);
		assertThat(mdcAtResolve).containsEntry("memberId", String.valueOf(MEMBER_ID));
		assertThat(output).contains("reason=BLACKLISTED");
		verifyNoInteractions(memberUseCase);
	}

	@Test
	@DisplayName("만료된 블랙리스트 토큰이면 기존처럼 INVALID_TOKEN으로 위임하고, 실패 사유는 BLACKLISTED만 기록한다")
	void expiredBlacklistedToken(CapturedOutput output) throws Exception {
		String token = expired(MEMBER_ID, "access");
		when(tokenBlacklistRepository.isBlacklisted(token)).thenReturn(true);

		filter.doFilter(request(token), new MockHttpServletResponse(), chain);

		assertThat(resolvedException[0]).isInstanceOf(InvalidTokenException.class);
		assertThat(mdcAtResolve).containsEntry("memberId", String.valueOf(MEMBER_ID));
		assertThat(output).contains("reason=BLACKLISTED").doesNotContain("reason=EXPIRED");
		verifyNoInteractions(memberUseCase);
	}

	@Test
	@DisplayName("서명이 유효하지 않은 토큰이면 INVALID_TOKEN으로 위임하고 memberId를 기록하지 않는다")
	void invalidSignatureToken(CapturedOutput output) throws Exception {
		String token = token(OTHER_KEY, ISSUER, String.valueOf(MEMBER_ID), "access", Instant.now().plusSeconds(600));

		filter.doFilter(request(token), new MockHttpServletResponse(), chain);

		assertThat(resolvedException[0]).isInstanceOf(InvalidTokenException.class);
		assertThat(mdcAtResolve).doesNotContainKey("memberId");
		assertThat(output).contains("reason=INVALID_SIGNATURE");
		verifyNoInteractions(memberUseCase);
	}

	@Test
	@DisplayName("JWT 검증 직후 블랙리스트 키가 TTL 만료로 사라져도, 검증 전에 조회한 결과로 로그아웃된 토큰을 거부한다")
	void blacklistKeyExpiresRightAfterValidation(CapturedOutput output) throws Exception {
		String token = valid(MEMBER_ID, "access");
		AtomicBoolean blacklistKeyExpired = new AtomicBoolean(false);
		when(tokenBlacklistRepository.isBlacklisted(token)).thenAnswer(invocation -> !blacklistKeyExpired.get());
		doAnswer(invocation -> {
			Object claims = invocation.callRealMethod();
			blacklistKeyExpired.set(true);
			return claims;
		}).when(jwtValidator).validate(token);

		filter.doFilter(request(token), new MockHttpServletResponse(), chain);

		assertThat(resolvedException[0]).isInstanceOf(InvalidTokenException.class);
		assertThat(mdcAtResolve).containsEntry("memberId", String.valueOf(MEMBER_ID));
		assertThat(output).contains("reason=BLACKLISTED");
		assertThat(chain.getRequest()).isNull();
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
		verifyNoInteractions(memberUseCase);
	}

	@Test
	@DisplayName("존재하지 않는 회원의 토큰이면 INVALID_TOKEN으로 위임하고 memberId와 원인을 기록한다")
	void memberNotFound(CapturedOutput output) throws Exception {
		when(memberUseCase.existsById(MEMBER_ID)).thenReturn(false);

		filter.doFilter(request(valid(MEMBER_ID, "access")), new MockHttpServletResponse(), chain);

		assertThat(resolvedException[0]).isInstanceOf(InvalidTokenException.class);
		assertThat(mdcAtResolve).containsEntry("memberId", String.valueOf(MEMBER_ID));
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
		assertThat(output).contains("reason=MEMBER_NOT_FOUND");
	}

	@Test
	@DisplayName("Authorization 헤더가 없으면 기존처럼 다음 필터로 진행하고 memberId를 기록하지 않는다")
	void noToken() throws Exception {
		filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/routes"), new MockHttpServletResponse(), chain);

		assertThat(chain.getRequest()).isNotNull();
		assertThat(MDC.get("memberId")).isNull();
		verifyNoInteractions(handlerExceptionResolver);
	}

	private MockHttpServletRequest request(String token) {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/routes");
		request.addHeader("Authorization", "Bearer " + token);
		return request;
	}
}
