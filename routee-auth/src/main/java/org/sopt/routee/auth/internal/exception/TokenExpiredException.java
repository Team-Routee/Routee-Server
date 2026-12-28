package org.sopt.routee.auth.internal.exception;

import java.util.Optional;

import org.sopt.routee.auth.internal.code.ErrorCode;
import org.sopt.routee.exception.BaseException;

public class TokenExpiredException extends BaseException {

	private final Long memberId;

	public TokenExpiredException() {
		super(ErrorCode.TOKEN_EXPIRED);
		this.memberId = null;
	}

	public TokenExpiredException(long memberId) {
		super(ErrorCode.TOKEN_EXPIRED);
		this.memberId = memberId;
	}

	public Optional<Long> memberId() {
		return Optional.ofNullable(memberId);
	}
}
