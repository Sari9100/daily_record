package com.familyos.integration.agent.security;

import com.familyos.common.context.AuthUser;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * architecture/23 §3.1, C-4 §3.1·§3.5(O6): 신원은 {@link AgentTokenFilter} 가 요청 속성에 남긴
 * {@link AuthUser} 뿐이다(옛 telegramUserId 폴백 없음). 생성자로 {@code HttpServletRequest} 를 받지
 * 않고 {@link RequestContextHolder} 로 현재 요청을 읽으므로, 실제 서블릿 요청을 직접 바인딩해 검증한다
 * (Mockito 정적 모킹 없이 — {@code mockito-inline} 추가 없이 이 프로젝트에서 바로 돌아간다).
 */
class AgentActorResolverTest {

    private static final AuthUser RESOLVED = new AuthUser(5L, null, 1L, FamilyRole.PARENT);

    private final AgentActorResolver resolver = new AgentActorResolver();

    @BeforeEach
    void bindRequest() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    @AfterEach
    void resetRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void 요청_속성에_신원이_있으면_그대로_반환한다() {
        RequestContextHolder.currentRequestAttributes()
                .setAttribute(AgentTokenFilter.RESOLVED_USER_ATTR, RESOLVED, RequestAttributes.SCOPE_REQUEST);

        assertThat(resolver.resolve()).isSameAs(RESOLVED);
    }

    @Test
    void 요청_속성이_없으면_401이다() {
        assertThatThrownBy(resolver::resolve)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void 요청_밖이면_401이다() {
        RequestContextHolder.resetRequestAttributes(); // 바인딩된 요청 자체가 없는 상태를 재현

        assertThatThrownBy(resolver::resolve)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.UNAUTHENTICATED);
    }
}
