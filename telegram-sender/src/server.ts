import { timingSafeEqual } from "node:crypto";
import express from "express";
import { getClient } from "./client.js";

const PORT = Number(process.env.PORT ?? 3000);
const SERVICE_TOKEN = process.env.TELEGRAM_SENDER_SERVICE_TOKEN ?? "";
const BOT_USERNAME = process.env.HERMES_BOT_USERNAME ?? "";

if (!SERVICE_TOKEN) {
  console.error("[telegram-sender] TELEGRAM_SENDER_SERVICE_TOKEN 미설정 — 모든 요청을 401로 거부합니다.");
}
if (!BOT_USERNAME) {
  console.error("[telegram-sender] HERMES_BOT_USERNAME 미설정 — 발신 대상을 알 수 없습니다.");
}

/** family-os-api의 HermesServiceTokenFilter와 동일하게 상수시간 비교(타이밍 공격 방지). */
function isValidToken(provided: string | undefined): boolean {
  if (!SERVICE_TOKEN || !provided) return false;
  const a = Buffer.from(provided);
  const b = Buffer.from(SERVICE_TOKEN);
  if (a.length !== b.length) return false;
  return timingSafeEqual(a, b);
}

const app = express();
app.use(express.json());

app.get("/health", (_req, res) => {
  res.json({ status: "UP", service: "family-os-telegram-sender" });
});

app.post("/send", async (req, res) => {
  if (!isValidToken(req.header("X-Service-Token"))) {
    res.status(401).json({ success: false, error: "invalid service token" });
    return;
  }
  const text = req.body?.text;
  if (typeof text !== "string" || text.trim().length === 0) {
    res.status(400).json({ success: false, error: "text is required" });
    return;
  }
  if (!BOT_USERNAME) {
    res.status(500).json({ success: false, error: "HERMES_BOT_USERNAME not configured" });
    return;
  }
  try {
    const client = await getClient();
    const sent = await client.sendMessage(BOT_USERNAME, { message: text });
    res.json({ success: true, messageId: sent.id });
  } catch (e) {
    console.error("[telegram-sender] send failed", e);
    res.status(502).json({ success: false, error: String(e) });
  }
});

/**
 * Hermes 봇과의 1:1 대화방에서 afterId보다 큰 id의 메시지를 시간순으로 반환(최대 50건).
 * GramJS getMessages는 기본 최신순(id 내림차순)이라 응답 전에 reverse() 한다.
 * fromMe=true는 우리가 보낸 말, false는 Hermes(상대방)의 응답 — 1:1 대화방이라 상대는
 * 항상 Hermes 봇 하나뿐이므로 발신자 구분이 필요 없다(group이 아님).
 */
app.get("/messages", async (req, res) => {
  if (!isValidToken(req.header("X-Service-Token"))) {
    res.status(401).json({ success: false, error: "invalid service token" });
    return;
  }
  if (!BOT_USERNAME) {
    res.status(500).json({ success: false, error: "HERMES_BOT_USERNAME not configured" });
    return;
  }
  const afterId = Number(req.query.afterId ?? 0);
  try {
    const client = await getClient();
    const messages = await client.getMessages(BOT_USERNAME, { minId: afterId, limit: 50 });
    const result = messages
      .filter((m) => typeof m.message === "string" && m.message.length > 0)
      .map((m) => ({
        id: m.id,
        text: m.message as string,
        fromMe: Boolean(m.out),
        sentAt: new Date((m.date ?? 0) * 1000).toISOString(),
      }))
      .reverse();
    res.json({ success: true, messages: result });
  } catch (e) {
    console.error("[telegram-sender] getMessages failed", e);
    res.status(502).json({ success: false, error: String(e) });
  }
});

app.listen(PORT, () => {
  console.log(`[telegram-sender] listening on :${PORT}`);
});
