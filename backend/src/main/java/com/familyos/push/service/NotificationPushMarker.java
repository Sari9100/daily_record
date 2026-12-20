package com.familyos.push.service;

import com.familyos.notification.entity.Notification;
import com.familyos.notification.repository.NotificationRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * [P6] "먼저 표시한 뒤 보낸다"의 먼저-표시 단계만 — 대상을 골라 {@code pushed_at}을 즉시 커밋한다.
 * {@link PushDispatcher}와 별도 빈으로 둔 이유: 같은 클래스 안에서 {@code this.메서드()}로 호출하면
 * {@code @Transactional} 프록시를 거치지 않아(자가 호출) 트랜잭션이 적용되지 않는다 — 전송이 실패해도
 * 다시 보내지지 않으려면(최대 1회) 이 마킹이 전송 시도 전에 반드시 커밋돼 있어야 한다.
 */
@Service
public class NotificationPushMarker {

    private final NotificationRepository notificationRepository;

    public NotificationPushMarker(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public List<Notification> markDueAsPushed(int batchSize) {
        Instant now = Instant.now();
        List<Notification> due = notificationRepository.findDueForPush(now, PageRequest.of(0, batchSize));
        due.forEach(n -> n.markPushed(now));
        return due;
    }
}
