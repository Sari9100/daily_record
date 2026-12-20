package com.familyos.push;

/**
 * [P7] 푸시 알림 내용 — 서비스 워커({@code sw.js})가 그대로 {@code showNotification(title, {body, tag,
 * data:{url}})}에 쓴다. {@code tag}는 같은 알림을 다시 보낼 때 하나로 합치는 키(예: {@code "n-"+알림id},
 * 08:00은 {@code "daily-"+날짜}).
 */
public record PushPayload(String title, String body, String url, String tag) {
}
