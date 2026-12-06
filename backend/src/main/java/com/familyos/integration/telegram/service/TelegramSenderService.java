package com.familyos.integration.telegram.service;

import com.familyos.common.context.FamilyContext;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.integration.telegram.TelegramSenderProperties;
import com.familyos.integration.telegram.client.TelegramSenderClient;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 본인 개인 텔레그램 계정으로 Hermes 봇과의 대화방에 메시지 발신/조회.
 *
 * <p><b>S2(C1, problems/14) 임시 조치</b>: 세션 주인 person만 호출 가능(그 외 404 — 존재 자체를 숨김).
 * 직접 연결 트랙(다중 세션)이 들어오면 이 경로 자체를 폐기할 예정이다.
 * {@link TelegramService}의 "행동 대행"(Hermes→우리) 흐름과는 반대 방향(우리→Hermes)이라
 * 별도 클래스로 분리했다.
 */
@Service
public class TelegramSenderService {

    private final TelegramSenderProperties props;
    private final TelegramSenderClient client;

    public TelegramSenderService(TelegramSenderProperties props, TelegramSenderClient client) {
        this.props = props;
        this.client = client;
    }

    /** @return 보낸 메시지의 Telegram message id — 이후 조회 시 afterId로 사용. */
    public long send(String text) {
        assertOwner();
        if (!props.isConfigured()) {
            throw new BusinessException("텔레그램 발신 기능이 아직 설정되지 않았습니다.");
        }
        return client.send(text);
    }

    /** afterId(exclusive) 이후 도착한 메시지(내 발신 포함, 시간순)를 조회. */
    public List<TelegramSenderClient.TelegramMessage> fetchMessages(long afterId) {
        assertOwner();
        if (!props.isConfigured()) {
            throw new BusinessException("텔레그램 발신 기능이 아직 설정되지 않았습니다.");
        }
        return client.fetchMessages(afterId);
    }

    /** 세션 주인이 아니면 기능 자체를 숨긴다(404) — problems/14 C1. */
    private void assertOwner() {
        Long me = FamilyContext.getPersonId();
        if (props.ownerPersonId() == null || !props.ownerPersonId().equals(me)) {
            throw NotFoundException.of("텔레그램 대화", me);
        }
    }
}
