package com.familyos.integration.telegram.security;

import com.familyos.common.context.AuthUser;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import com.familyos.common.error.NotFoundException;
import com.familyos.integration.telegram.entity.TelegramPersonMap;
import com.familyos.integration.telegram.repository.TelegramPersonMapRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * architecture/23 §3.1 신원 우선순위: X-Agent-Token(요청 속성) &gt; telegramUserId &gt; 400.
 * 위조 시도(둘 다 보냄 — 토큰이 이김)를 포함한다.
 */
@ExtendWith(MockitoExtension.class)
class TelegramActorResolverTest {

    private static final Long TG_USER = 999L;
    private static final Long TOKEN_PERSON_ID = 5L;
    private static final Long TOKEN_FAMILY_ID = 1L;
    private static final AuthUser FROM_TOKEN = new AuthUser(TOKEN_PERSON_ID, null, TOKEN_FAMILY_ID, FamilyRole.PARENT);

    @Mock TelegramPersonMapRepository mapRepository;
    @Mock FamilyMembershipRepository membershipRepository;
    @Mock HttpServletRequest request;

    TelegramActorResolver resolver;

    private void setUp() {
        resolver = new TelegramActorResolver(mapRepository, membershipRepository, request);
    }

    @Test
    void 에이전트_토큰이_있으면_telegramUserId가_같이_와도_토큰_신원이_이긴다_위조시도() {
        setUp();
        when(request.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR)).thenReturn(FROM_TOKEN);
        // 다른 사람의 telegramUserId 를 같이 보냈다고 가정 — 그래도 토큰이 이겨야 한다.
        Long someoneElsesTelegramId = 111L;

        AuthUser result = resolver.resolve(someoneElsesTelegramId);

        assertThat(result).isSameAs(FROM_TOKEN);
        verify(mapRepository, never()).findByTelegramUserId(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void 토큰만_있어도_telegramUserId_없이_동작한다() {
        setUp();
        when(request.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR)).thenReturn(FROM_TOKEN);

        AuthUser result = resolver.resolve(null);

        assertThat(result).isSameAs(FROM_TOKEN);
    }

    @Test
    void 토큰이_없으면_기존_telegramUserId_경로를_쓴다() {
        setUp();
        when(request.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR)).thenReturn(null);
        when(mapRepository.findByTelegramUserId(TG_USER))
                .thenReturn(Optional.of(new TelegramPersonMap(TOKEN_FAMILY_ID, TOKEN_PERSON_ID, TG_USER)));
        when(membershipRepository.findByFamily_IdAndPerson_Id(TOKEN_FAMILY_ID, TOKEN_PERSON_ID))
                .thenReturn(Optional.of(new FamilyMembership(
                        new Family("우리집"), new Person("사리", null, null), FamilyRole.PARENT, Instant.now())));

        AuthUser result = resolver.resolve(TG_USER);

        assertThat(result.personId()).isEqualTo(TOKEN_PERSON_ID);
        assertThat(result.familyId()).isEqualTo(TOKEN_FAMILY_ID);
    }

    @Test
    void 매핑되지_않은_telegramUserId는_404() {
        setUp();
        when(request.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR)).thenReturn(null);
        when(mapRepository.findByTelegramUserId(TG_USER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> resolver.resolve(TG_USER)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void 토큰도_telegramUserId도_없으면_400() {
        setUp();
        when(request.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR)).thenReturn(null);

        assertThatThrownBy(() -> resolver.resolve(null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.VALIDATION_ERROR);
    }
}
