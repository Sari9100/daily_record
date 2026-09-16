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
    await client.sendMessage(BOT_USERNAME, { message: text });
    res.json({ success: true });
  } catch (e) {
    console.error("[telegram-sender] send failed", e);
    res.status(502).json({ success: false, error: String(e) });
  }
});

app.listen(PORT, () => {
  console.log(`[telegram-sender] listening on :${PORT}`);
});
