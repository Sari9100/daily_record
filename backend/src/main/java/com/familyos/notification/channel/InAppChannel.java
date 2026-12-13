package com.familyos.notification.channel;

import com.familyos.notification.entity.Notification;
import org.springframework.stereotype.Component;

/** [N14] 앱 내 벨 — 행 저장 자체가 전달이므로 여기서는 아무것도 하지 않는다. */
@Component
public class InAppChannel implements NotificationChannel {

    @Override
    public void deliver(Notification notification, String message) {
        // no-op — 저장된 행을 GET /notifications가 그대로 노출한다.
    }
}
