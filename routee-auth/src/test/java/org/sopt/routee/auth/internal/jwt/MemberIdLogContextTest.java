package org.sopt.routee.auth.internal.jwt;

import static org.assertj.core.api.Assertions.*;
import static org.sopt.routee.auth.support.TestTokens.*;

import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;

class MemberIdLogContextTest {

	private static final long MEMBER_ID = 7L;

	private final MemberIdLogContext memberIdLogContext = new MemberIdLogContext(KEY, PROPERTIES, new JwtParser());

	@AfterEach
	void tearDown() {
		MDC.clear();
	}

	@Test
	@DisplayName("유효한 토큰에서 memberId를 기록한다")
	void validToken() {
		memberIdLogContext.bindFromToken(valid(MEMBER_ID, "access"));

		assertThat(MDC.get("memberId")).isEqualTo(String.valueOf(MEMBER_ID));
	}

	@Test
	@DisplayName("서명과 issuer가 유효하면 만료된 토큰에서도 memberId를 기록한다")
	void expiredToken() {
		memberIdLogContext.bindFromToken(expired(MEMBER_ID, "access"));

		assertThat(MDC.get("memberId")).isEqualTo(String.valueOf(MEMBER_ID));
	}

	@Test
	@DisplayName("만료 토큰의 서명이 일치하지 않으면 memberId를 기록하지 않는다")
	void expiredTokenWithInvalidSignature() {
		memberIdLogContext.bindFromToken(
			token(OTHER_KEY, ISSUER, String.valueOf(MEMBER_ID), "access", Instant.now().minusSeconds(600)));

		assertThat(MDC.get("memberId")).isNull();
	}

	@Test
	@DisplayName("만료 토큰의 issuer가 일치하지 않으면 memberId를 기록하지 않는다")
	void expiredTokenWithInvalidIssuer() {
		memberIdLogContext.bindFromToken(
			token(KEY, "other-issuer", String.valueOf(MEMBER_ID), "access", Instant.now().minusSeconds(600)));

		assertThat(MDC.get("memberId")).isNull();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {"not.a.jwt", "garbage"})
	@DisplayName("파싱할 수 없는 토큰이어도 예외 없이 아무것도 기록하지 않는다")
	void unparsableToken(String token) {
		assertThatCode(() -> memberIdLogContext.bindFromToken(token)).doesNotThrowAnyException();

		assertThat(MDC.get("memberId")).isNull();
	}
}
