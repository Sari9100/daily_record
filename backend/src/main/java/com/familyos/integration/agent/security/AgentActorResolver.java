package com.familyos.integration.agent.security;

import com.familyos.common.context.AuthUser;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Hermes 내부 API(architecture/23 §1~3) 행동 주체(actingAs) 결정의 단일 지점.
 *
 * <p>(C-4 §3.1·§3.5 O6) {@link AgentTokenFilter} 가 {@code X-Agent-Token} 을 검증해 요청 속성에
 * 남겨둔 {@link AuthUser} 만 쓴다 — 옛 {@code telegramUserId} 폴백은 없앴다(위조 방지도 더 이상 신경
 * 쓸 필요 없음, 입력 자체가 없다).
 *
 * <p>생성자로 {@code HttpServletRequest} 를 주입받지 않는다 — {@link RequestContextHolder} 로 현재
 * 요청의 속성을 읽는다. 그래야 이 빈이 {@code webEnvironment=NONE} 컨텍스트에서도 생성된다(O6).
 * 요청 밖이거나(바인딩된 요청 자체가 없음) 속성이 없으면 401.
 */
@Component
public class AgentActorResolver {

    public AuthUser resolve() {
        RequestAttributes attrs;
        try {
            attrs = RequestContextHolder.currentRequestAttributes();
        } catch (IllegalStateException e) {
            throw unauthenticated();
        }
        AuthUser user = (AuthUser) attrs.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR, RequestAttributes.SCOPE_REQUEST);
        if (user == null) {
            throw unauthenticated();
        }
        return user;
    }

    private static BusinessException unauthenticated() {
        return new BusinessException(ErrorCode.UNAUTHENTICATED, "유효한 에이전트 토큰이 필요합니다.");
    }
}
