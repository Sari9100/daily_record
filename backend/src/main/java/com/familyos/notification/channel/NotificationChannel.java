package com.familyos.notification.channel;

import com.familyos.notification.entity.Notification;

/**
 * [N14] 알림 전달 채널 확장점. 지금은 앱 내 벨(저장 자체가 전달)뿐이지만, 이후 푸시·이메일 채널이
 * 생기면 구현체만 추가한다. 전달 이력 테이블은 만들지 않는다.
 */
public interface NotificationChannel {

    void deliver(Notification notification, String message);
}
