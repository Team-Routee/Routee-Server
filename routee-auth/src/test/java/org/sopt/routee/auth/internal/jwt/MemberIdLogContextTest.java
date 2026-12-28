package org.sopt.routee.auth.internal.jwt;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class MemberIdLogContextTest {

	private final MemberIdLogContext memberIdLogContext = new MemberIdLogContext();

	@AfterEach
	void tearDown() {
		MDC.clear();
	}

	@Test
	@DisplayName("memberId를 MDC에 기록한다")
	void bind() {
		memberIdLogContext.bind(7L);

		assertThat(MDC.get("memberId")).isEqualTo("7");
	}

	@Test
	@DisplayName("기록된 memberId가 없으면 bindIfAbsent로 기록한다")
	void bindIfAbsentWhenEmpty() {
		memberIdLogContext.bindIfAbsent(7L);

		assertThat(MDC.get("memberId")).isEqualTo("7");
	}

	@Test
	@DisplayName("이미 기록된 memberId가 있으면 bindIfAbsent로 덮어쓰지 않는다")
	void bindIfAbsentDoesNotOverwrite() {
		memberIdLogContext.bind(1L);

		memberIdLogContext.bindIfAbsent(2L);

		assertThat(MDC.get("memberId")).isEqualTo("1");
	}
}
