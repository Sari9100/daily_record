package com.familyos.integration.telegram.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.NotFoundException;
import com.familyos.integration.telegram.TelegramSenderProperties;
import com.familyos.integration.telegram.client.TelegramSenderClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * architecture/17 §9-T7 / §6(C1, problems/14): /me/telegram/send, /messages 는
 * 텔레그램 세션 주인(ownerPersonId)만 쓸 수 있다. 미설정·타인은 404(존재 자체를 숨김).
 */
@ExtendWith(MockitoExtension.class)
class TelegramSenderServiceTest {

    private static final Long FAMILY_ID = 1L;
    private static final Long OWNER = 10L;
    private static final Long OTHER = 20L;

    @Mock TelegramSenderClient client;

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private TelegramSenderService serviceWithOwner(Long ownerPersonId) {
        TelegramSenderProperties props = new TelegramSenderProperties("http://sender", "token", ownerPersonId);
        return new TelegramSenderService(props, client);
    }

    @Test
    void ownerPersonId_미설정이면_누구나_404() {
        TelegramSenderService service = serviceWithOwner(null);
        FamilyContext.set(new AuthUser(OWNER, 1L, FAMILY_ID, FamilyRole.PARENT));

        assertThatThrownBy(() -> service.send("안녕")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.fetchMessages(0L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void 세션주인이_아니면_404() {
        TelegramSenderService service = serviceWithOwner(OWNER);
        FamilyContext.set(new AuthUser(OTHER, 2L, FAMILY_ID, FamilyRole.PARENT));

        assertThatThrownBy(() -> service.send("안녕")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void 세션주인은_정상_호출된다() {
        TelegramSenderService service = serviceWithOwner(OWNER);
        FamilyContext.set(new AuthUser(OWNER, 1L, FAMILY_ID, FamilyRole.PARENT));
        when(client.send("안녕")).thenReturn(123L);

        long messageId = service.send("안녕");

        assertThat(messageId).isEqualTo(123L);
    }

    @Test
    void 세션주인의_메시지조회도_정상_호출된다() {
        TelegramSenderService service = serviceWithOwner(OWNER);
        FamilyContext.set(new AuthUser(OWNER, 1L, FAMILY_ID, FamilyRole.PARENT));
        when(client.fetchMessages(0L)).thenReturn(java.util.List.of());

        assertThat(service.fetchMessages(0L)).isEmpty();
    }
}
