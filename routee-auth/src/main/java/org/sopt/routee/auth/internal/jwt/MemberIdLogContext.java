package org.sopt.routee.auth.internal.jwt;

import org.slf4j.MDC;
import org.sopt.routee.logging.MdcKeys;
import org.springframework.stereotype.Component;

@Component
public class MemberIdLogContext {

	public void bind(long memberId) {
		MDC.put(MdcKeys.MEMBER_ID.getKey(), String.valueOf(memberId));
	}

	public void bindIfAbsent(long memberId) {
		if (MDC.get(MdcKeys.MEMBER_ID.getKey()) == null) {
			bind(memberId);
		}
	}
}
