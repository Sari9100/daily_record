// 최초 1회, 로컬(또는 서버에 SSH로 접속해)에서 직접 실행: npm run login
// 실행 전 TELEGRAM_API_ID/TELEGRAM_API_HASH 환경변수(또는 .env)가 필요하다(my.telegram.org 발급).
// 실행하면 전화번호 → Telegram이 보내는 코드 → (2단계 인증 설정 시) 비밀번호를 순서대로
// 물어보고, 성공하면 세션 문자열을 콘솔에 출력한다 — 이 값을 .env의
// TELEGRAM_SESSION_STRING에 그대로 붙여넣는다. 이 스크립트는 daily-record-analysis
// 분석 세션은 물론 어떤 자동화 세션도 대신 실행할 수 없다(실시간 코드 입력 필요).
import { TelegramClient } from "telegram";
import { StringSession } from "telegram/sessions/index.js";
import input from "input";

const API_ID = Number(process.env.TELEGRAM_API_ID ?? "0");
const API_HASH = process.env.TELEGRAM_API_HASH ?? "";

async function main() {
  if (!API_ID || !API_HASH) {
    console.error("TELEGRAM_API_ID/TELEGRAM_API_HASH 환경변수를 먼저 설정하세요(my.telegram.org에서 발급).");
    process.exit(1);
  }
  const client = new TelegramClient(new StringSession(""), API_ID, API_HASH, { connectionRetries: 5 });
  await client.start({
    phoneNumber: async () => await input.text("전화번호(+82...): "),
    password: async () => await input.text("2단계 인증 비밀번호(없으면 Enter): "),
    phoneCode: async () => await input.text("Telegram으로 받은 코드: "),
    onError: (err) => console.error(err),
  });
  console.log("\n로그인 성공. 아래 세션 문자열을 .env의 TELEGRAM_SESSION_STRING에 그대로 붙여넣으세요:\n");
  console.log(client.session.save());
  await client.disconnect();
  process.exit(0);
}

main();
