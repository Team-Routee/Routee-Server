package org.sopt.routee.auth.internal.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.sopt.routee.auth.support.TestTokens.*;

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
import org.sopt.routee.auth.internal.jwt.JwtProvider;
import org.sopt.routee.auth.internal.jwt.JwtValidator;
import org.sopt.routee.auth.internal.jwt.MemberIdLogContext;
import org.sopt.routee.auth.internal.repository.RefreshTokenRepository;
import org.sopt.routee.auth.internal.repository.TokenBlacklistRepository;
import org.sopt.routee.auth.internal.service.dto.result.TokenResult;
import org.sopt.routee.external.api.port.OidcVerifyPort;
import org.sopt.routee.member.api.usecase.MemberUseCase;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class AuthServiceTest {

	private static final long MEMBER_ID = 7L;

	@Mock
	private OidcVerifyPort oidcVerifyPort;

	@Mock
	private MemberUseCase memberUseCase;

	@Mock
	private RefreshTokenRepository refreshTokenRepository;

	@Mock
	private TokenBlacklistRepository tokenBlacklistRepository;

	private AuthService authService;

	@BeforeEach
	void setUp() {
		JwtParser jwtParser = new JwtParser();
		MemberIdLogContext memberIdLogContext = new MemberIdLogContext();
		authService = new AuthService(
			oidcVerifyPort,
			memberUseCase,
			new JwtProvider(KEY, PROPERTIES),
			new JwtValidator(KEY, PROPERTIES, jwtParser),
			jwtParser,
			PROPERTIES,
			refreshTokenRepository,
			tokenBlacklistRepository,
			memberIdLogContext
		);
	}

	@AfterEach
	void tearDown() {
		MDC.clear();
	}

	@Test
	@DisplayName("재발급에 성공하면 새 토큰 쌍을 발급하고 memberId와 성공 로그를 남긴다")
	void reissueSucceeded(CapturedOutput output) {
		String refreshToken = valid(MEMBER_ID, "refresh");
		when(refreshTokenRepository.deleteIfExists(refreshToken)).thenReturn(true);

		TokenResult result = authService.reissue(refreshToken);

		assertThat(result.accessToken()).isNotBlank();
		assertThat(result.refreshToken()).isNotBlank();
		verify(refreshTokenRepository).save(eq(result.refreshToken()), any());
		assertThat(MDC.get("memberId")).isEqualTo(String.valueOf(MEMBER_ID));
		assertThat(output).contains("Token reissue succeeded. memberId=" + MEMBER_ID);
	}

	@Test
	@DisplayName("만료된 Refresh Token이면 기존처럼 TOKEN_EXPIRED이며 memberId를 바인딩한 뒤 EXPIRED 로그를 남긴다")
	void expiredRefreshToken(CapturedOutput output) {
		assertThatThrownBy(() -> authService.reissue(expired(MEMBER_ID, "refresh")))
			.isInstanceOf(TokenExpiredException.class);

		assertThat(MDC.get("memberId")).isEqualTo(String.valueOf(MEMBER_ID));
		assertThat(output).contains("reason=EXPIRED");
		verifyNoInteractions(refreshTokenRepository);
	}

	@Test
	@DisplayName("로그아웃 시 Refresh Token이 만료되면 TOKEN_EXPIRED이며, 필터에서 인증된 memberId를 덮어쓰지 않고 EXPIRED 로그를 남긴다")
	void logoutWithExpiredRefreshToken(CapturedOutput output) {
		MDC.put("memberId", String.valueOf(MEMBER_ID));

		assertThatThrownBy(() -> authService.logout(valid(MEMBER_ID, "access"), expired(2L, "refresh")))
			.isInstanceOf(TokenExpiredException.class);

		assertThat(MDC.get("memberId")).isEqualTo(String.valueOf(MEMBER_ID));
		assertThat(output).contains("reason=EXPIRED");
		verifyNoInteractions(tokenBlacklistRepository, refreshTokenRepository);
	}

	@Test
	@DisplayName("로그아웃 시 Access Token이 만료되면 TOKEN_EXPIRED이며 memberId를 바인딩한 뒤 EXPIRED 로그를 남긴다")
	void logoutWithExpiredAccessToken(CapturedOutput output) {
		assertThatThrownBy(() -> authService.logout(expired(MEMBER_ID, "access"), valid(MEMBER_ID, "refresh")))
			.isInstanceOf(TokenExpiredException.class);

		assertThat(MDC.get("memberId")).isEqualTo(String.valueOf(MEMBER_ID));
		assertThat(output).contains("reason=EXPIRED");
		verifyNoInteractions(tokenBlacklistRepository, refreshTokenRepository);
	}

	@Test
	@DisplayName("Access Token으로 재발급을 요청하면 기존처럼 INVALID_TOKEN이며 원인을 NOT_REFRESH_TOKEN으로 기록한다")
	void notRefreshToken(CapturedOutput output) {
		assertThatThrownBy(() -> authService.reissue(valid(MEMBER_ID, "access")))
			.isInstanceOf(InvalidTokenException.class);

		assertThat(MDC.get("memberId")).isEqualTo(String.valueOf(MEMBER_ID));
		assertThat(output).contains("reason=NOT_REFRESH_TOKEN");
		verifyNoInteractions(refreshTokenRepository);
	}

	@Test
	@DisplayName("저장소에 Refresh Token이 없으면 기존처럼 INVALID_TOKEN이며 원인을 REFRESH_TOKEN_NOT_FOUND로 기록한다")
	void refreshTokenNotFound(CapturedOutput output) {
		String refreshToken = valid(MEMBER_ID, "refresh");
		when(refreshTokenRepository.deleteIfExists(refreshToken)).thenReturn(false);

		assertThatThrownBy(() -> authService.reissue(refreshToken)).isInstanceOf(InvalidTokenException.class);

		assertThat(MDC.get("memberId")).isEqualTo(String.valueOf(MEMBER_ID));
		assertThat(output).contains("reason=REFRESH_TOKEN_NOT_FOUND");
		verify(refreshTokenRepository, never()).save(any(), any());
	}
}
