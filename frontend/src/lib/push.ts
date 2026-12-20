import { Platform } from 'react-native';
import { subscribePush, unsubscribePush, type PushSubscribeBody } from '@/api/push';
import { isStandaloneWebApp } from './storage';

/**
 * [N-4a P20] 웹 푸시 전용(웹에서만 분기) — 네이티브(APK) 푸시는 N-4b.
 *
 * - `unsupported`: 이 브라우저는 Push API 자체를 지원하지 않는다.
 * - `ios-needs-home-screen`: iPhone/iPad Safari인데 아직 홈 화면 앱(standalone)이 아니다 — iOS는
 *   홈 화면에 추가한 뒤에만 웹 푸시가 된다.
 * - `supported`: 지금 바로 켤 수 있다.
 */
export type PushSupport = 'unsupported' | 'ios-needs-home-screen' | 'supported';

function isIOS(): boolean {
  return typeof navigator !== 'undefined' && /iPhone|iPad|iPod/.test(navigator.userAgent);
}

function hasPushApi(): boolean {
  return (
    typeof navigator !== 'undefined' &&
    'serviceWorker' in navigator &&
    typeof window !== 'undefined' &&
    'PushManager' in window &&
    'Notification' in window
  );
}

export function pushSupport(): PushSupport {
  if (Platform.OS !== 'web' || !hasPushApi()) return 'unsupported';
  if (isIOS() && !isStandaloneWebApp()) return 'ios-needs-home-screen';
  return 'supported';
}

export type PushState = { permission: NotificationPermission | 'unsupported'; subscribed: boolean };

/** 브라우저에서 직접 읽는다 — 서버에 묻지 않는다(권한·구독은 기기별 상태). */
export async function getPushState(): Promise<PushState> {
  if (pushSupport() !== 'supported') {
    return { permission: 'unsupported', subscribed: false };
  }
  const registration = await navigator.serviceWorker.getRegistration();
  const subscription = registration ? await registration.pushManager.getSubscription() : null;
  return { permission: Notification.permission, subscribed: subscription != null };
}

/** base64url(서버가 주는 VAPID 공개키 표기) → `applicationServerKey`가 받는 `Uint8Array`. */
function urlBase64ToUint8Array(base64url: string): Uint8Array {
  const padding = '='.repeat((4 - (base64url.length % 4)) % 4);
  const base64 = (base64url + padding).replace(/-/g, '+').replace(/_/g, '/');
  const raw = atob(base64);
  const output = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) {
    output[i] = raw.charCodeAt(i);
  }
  return output;
}

function subscriptionToBody(subscription: PushSubscription): PushSubscribeBody {
  const json = subscription.toJSON();
  return {
    kind: 'WEB',
    endpoint: subscription.endpoint,
    keys: { p256dh: json.keys?.p256dh ?? '', auth: json.keys?.auth ?? '' },
    userAgent: typeof navigator !== 'undefined' ? navigator.userAgent : undefined,
  };
}

/**
 * [P20] 반드시 탭(클릭) 핸들러 안에서 호출할 것 — `Notification.requestPermission()`은 사용자 입력
 * 없이 부르면 브라우저가 거부하거나 무시한다.
 */
export async function enablePush(vapidPublicKey: string): Promise<void> {
  if (pushSupport() !== 'supported') {
    throw new Error('이 기기에서는 푸시를 켤 수 없어요.');
  }
  const registration = await navigator.serviceWorker.register('/sw.js');
  const permission = await Notification.requestPermission();
  if (permission !== 'granted') {
    throw new Error('알림이 차단돼 있어요. 기기 설정에서 허용해 주세요.');
  }
  const subscription = await registration.pushManager.subscribe({
    userVisibleOnly: true,
    // TS lib.dom의 PushSubscriptionOptionsInit은 ArrayBuffer로 고정된 뷰를 요구하지만,
    // Uint8Array는 실행 시 BufferSource를 그대로 만족한다(순수 타입 표기 차이) — 캐스트로 해결.
    applicationServerKey: urlBase64ToUint8Array(vapidPublicKey) as BufferSource,
  });
  await subscribePush(subscriptionToBody(subscription));
}

export async function disablePush(): Promise<void> {
  if (pushSupport() !== 'supported') return;
  const registration = await navigator.serviceWorker.getRegistration();
  const subscription = registration ? await registration.pushManager.getSubscription() : null;
  if (!subscription) return;
  const endpoint = subscription.endpoint;
  await subscription.unsubscribe();
  await unsubscribePush(endpoint);
}

/**
 * [P20] 앱 시작(로그인 상태) 뒤 한 번 — 권한이 이미 granted고 브라우저에 구독이 남아 있으면 서버에
 * 다시 등록한다. 기기 소유자가 바뀌었거나(다른 사람 로그인) 서버 쪽 행이 지워진 경우를 복구한다.
 * 실패해도 조용히 무시한다(다음 시작 때 다시 시도).
 */
export async function syncPushSubscription(): Promise<void> {
  if (pushSupport() !== 'supported' || Notification.permission !== 'granted') {
    return;
  }
  try {
    const registration = await navigator.serviceWorker.getRegistration();
    const subscription = registration ? await registration.pushManager.getSubscription() : null;
    if (!subscription) return;
    await subscribePush(subscriptionToBody(subscription));
  } catch {
    // 조용히 무시 — 다음 시작 때 다시 시도.
  }
}
