import { TelegramClient } from "telegram";
import { StringSession } from "telegram/sessions/index.js";

const API_ID = Number(process.env.TELEGRAM_API_ID ?? "0");
const API_HASH = process.env.TELEGRAM_API_HASH ?? "";
const SESSION_STRING = process.env.TELEGRAM_SESSION_STRING ?? "";

let clientPromise: Promise<TelegramClient> | null = null;

/**
 * MTProto 연결은 유지형이라 요청마다 재연결하지 않고 최초 1회만 초기화해 재사용한다.
 * TELEGRAM_SESSION_STRING 은 scripts/login.ts 를 사용자가 직접 1회 실행해 발급받은 값이다
 * (features/03_phase2_telegram_send_design.md §3-1 참고) — 이 값 없이는 기동은 되지만
 * 첫 발신 시도에서 에러가 난다(실패를 빠르게 드러내기 위해 앱 기동 자체는 막지 않음).
 */
export function getClient(): Promise<TelegramClient> {
  if (!clientPromise) {
    clientPromise = (async () => {
      if (!API_ID || !API_HASH || !SESSION_STRING) {
        throw new Error(
          "TELEGRAM_API_ID/TELEGRAM_API_HASH/TELEGRAM_SESSION_STRING 미설정 — " +
            "scripts/login.ts 를 먼저 실행해 세션을 발급받으세요.",
        );
      }
      const client = new TelegramClient(new StringSession(SESSION_STRING), API_ID, API_HASH, {
        connectionRetries: 5,
      });
      await client.connect();
      return client;
    })();
  }
  return clientPromise;
}
