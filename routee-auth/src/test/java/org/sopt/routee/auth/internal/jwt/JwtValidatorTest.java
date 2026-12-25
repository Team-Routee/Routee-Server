package org.sopt.routee.auth.internal.jwt;

import static org.assertj.core.api.Assertions.*;
import static org.sopt.routee.auth.support.TestTokens.*;

import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.sopt.routee.auth.internal.exception.InvalidTokenException;
import org.sopt.routee.auth.internal.exception.TokenExpiredException;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class JwtValidatorTest {

	private static final long MEMBER_ID = 7L;

	private final JwtValidator jwtValidator = new JwtValidator(KEY, PROPERTIES, new JwtParser());

	@AfterEach
	void tearDown() {
		MDC.clear();
	}

	@Test
	@DisplayName("서명과 issuer가 유효한 만료 토큰은 TOKEN_EXPIRED 예외에 memberId를 담고, MDC 바인딩과 EXPIRED 로그는 호출부에 맡긴다")
	void expiredToken(CapturedOutput output) {
		String token = expired(MEMBER_ID, "access");

		assertThatThrownBy(() -> jwtValidator.validate(token))
			.isInstanceOfSatisfying(TokenExpiredException.class,
				e -> assertThat(e.memberId()).contains(MEMBER_ID));

		assertThat(MDC.get("memberId")).isNull();
		assertThat(output).doesNotContain("reason=EXPIRED");
	}

	@Test
	@DisplayName("만료 토큰이라도 서명이 일치하지 않으면 INVALID_TOKEN이며 원인을 INVALID_SIGNATURE로 기록한다")
	void expiredTokenWithInvalidSignature(CapturedOutput output) {
		String token = token(OTHER_KEY, ISSUER, String.valueOf(MEMBER_ID), "access", Instant.now().minusSeconds(600));

		assertThatThrownBy(() -> jwtValidator.validate(token)).isInstanceOf(InvalidTokenException.class);

		assertThat(output).contains("reason=INVALID_SIGNATURE");
	}

	@Test
	@DisplayName("만료 토큰의 issuer가 일치하지 않으면 기존 응답(TOKEN_EXPIRED)은 유지하되 memberId를 담지 않는다")
	void expiredTokenWithInvalidIssuer() {
		String token = token(KEY, "other-issuer", String.valueOf(MEMBER_ID), "access", Instant.now().minusSeconds(600));

		assertThatThrownBy(() -> jwtValidator.validate(token))
			.isInstanceOfSatisfying(TokenExpiredException.class, e -> assertThat(e.memberId()).isEmpty());
	}

	@Test
	@DisplayName("만료되지 않은 토큰의 issuer가 일치하지 않으면 INVALID_CLAIM으로 분류한다")
	void validTokenWithInvalidIssuer(CapturedOutput output) {
		String token = token(KEY, "other-issuer", String.valueOf(MEMBER_ID), "access", Instant.now().plusSeconds(600));

		assertThatThrownBy(() -> jwtValidator.validate(token)).isInstanceOf(InvalidTokenException.class);

		assertThat(output).contains("reason=INVALID_CLAIM");
	}

	@Test
	@DisplayName("만료 토큰의 subject가 숫자가 아니면 기존 응답은 유지하고 memberId를 담지 않는다")
	void expiredTokenWithNonNumericSubject() {
		String token = token(KEY, ISSUER, "abc", "access", Instant.now().minusSeconds(600));

		assertThatThrownBy(() -> jwtValidator.validate(token))
			.isInstanceOfSatisfying(TokenExpiredException.class, e -> assertThat(e.memberId()).isEmpty());
	}
}
