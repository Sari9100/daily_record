package com.familyos.push.service;

import com.familyos.push.PushPayload;
import com.familyos.push.entity.PushSubscription;
import com.familyos.push.repository.PushSubscriptionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * [P6·P8·P16] 한 사람의 구독 전부로 보내고, 결과에 따라 구독을 갱신·삭제한다 — 디스패처(알림 1건),
 * 08:00 작업, {@code /test} 엔드포인트(디스패처를 거치지 않는 즉시 전송)가 모두 이 서비스를 공유해
 * 실패 처리 규칙(P8)을 한 곳에서만 구현한다.
 */
@Service
public class PushSendService {

    private final PushSubscriptionRepository subscriptionRepository;
    private final WebPushSender sender;

    public PushSendService(PushSubscriptionRepository subscriptionRepository, WebPushSender sender) {
        this.subscriptionRepository = subscriptionRepository;
        this.sender = sender;
    }

    public record SendResult(int sent, int failed) {
    }

    /**
     * [P6, P8] 404/410 → 구독 삭제. 그 밖의 실패 → failure_count+1(+20회 이상이면 삭제).
     * 성공 → failure_count=0, last_success_at. 다른 가족의 구독은 애초에 조회되지 않는다(family_id로 조회).
     */
    @Transactional
    public SendResult sendToPerson(Long familyId, Long personId, PushPayload payload) {
        List<PushSubscription> subscriptions = subscriptionRepository.findByFamilyIdAndPersonId(familyId, personId);
        int sent = 0;
        int failed = 0;
        for (PushSubscription subscription : subscriptions) {
            WebPushSender.Outcome outcome = sender.send(subscription, payload);
            switch (outcome) {
                case SUCCESS -> {
                    subscription.recordSuccess(Instant.now());
                    sent++;
                }
                case GONE -> {
                    subscriptionRepository.delete(subscription);
                    failed++;
                }
                case FAILURE -> {
                    subscription.recordFailure();
                    if (subscription.shouldBeRemoved()) {
                        subscriptionRepository.delete(subscription);
                    }
                    failed++;
                }
            }
        }
        return new SendResult(sent, failed);
    }
}
