// family-os-mcp — Family OS 전용 MCP 서버 (Streamable HTTP)
// 설계: scratchpad/deploy-integration-plan.md, phase-drafts.md (Phase 6), member-provisioning.md
//       architecture/23 §3.2(앱 ↔ Hermes 직접 연결, 2026-12)
//
// 역할: Hermes(구성원별 프로필) → POST /mcp → family-os-api REST 어댑터.
// 신원(architecture/23 §3.1): X-Agent-Token 또는 X-Telegram-User-Id 중 하나가 필요(fail-closed).
//   둘 다 있으면 토큰을 쓴다. 토큰 모드에서는 family-os-api 호출에 telegramUserId 인자를 보내지
//   않고(위변조 방지 — LLM 인자 아님) X-Agent-Token 헤더만 전달한다. 기존 ledger 프로필
//   (X-Telegram-User-Id)과의 호환은 그대로 유지한다.
// 토큰 값은 어떤 경우에도 로그에 남기지 않는다. 아웃바운드는 X-Service-Token(+토큰 모드면 X-Agent-Token).
// ※ SDK 버전별 API 차이 가능 — registerTool / StreamableHTTPServerTransport 시그니처는 설치 버전에 맞춰 조정.

import express from "express";
import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StreamableHTTPServerTransport } from "@modelcontextprotocol/sdk/server/streamableHttp.js";
import { z } from "zod";

const API_BASE = process.env.FAMILYOS_API_BASE_URL ?? "http://family-os-api:8080/api/v1";
const SERVICE_TOKEN = process.env.FAMILYOS_SERVICE_TOKEN ?? "";
const PORT = Number(process.env.PORT ?? 3000);

if (!SERVICE_TOKEN) {
  console.error("[family-os-mcp] FAMILYOS_SERVICE_TOKEN 미설정 — family-os-api 가 401 로 거부합니다.");
}

type Query = Record<string, string | number | boolean | undefined>;

/** 요청 1건의 신원(architecture/23 §3.1) — 토큰 모드가 있으면 그것만, 없으면 텔레그램 id. */
type Identity = { kind: "token"; token: string } | { kind: "telegram"; tg: string };

async function callApi(
  method: string,
  path: string,
  opts: { body?: unknown; query?: Query; agentToken?: string },
): Promise<string> {
  const url = new URL(API_BASE + path);
  if (opts.query) {
    for (const [k, v] of Object.entries(opts.query)) {
      if (v !== undefined && v !== null) url.searchParams.set(k, String(v));
    }
  }
  const headers: Record<string, string> = {
    "X-Service-Token": SERVICE_TOKEN,
    "Content-Type": "application/json",
  };
  if (opts.agentToken) {
    headers["X-Agent-Token"] = opts.agentToken;
  }
  const res = await fetch(url, {
    method,
    headers,
    body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
  });
  const text = await res.text();
  return text || `{"success":false,"error":{"message":"empty response (${res.status})"}}`;
}

function ok(text: string) {
  return { content: [{ type: "text" as const, text }] };
}

/** 토큰 모드면 비워둔다(telegramUserId 인자를 보내지 않음 — 신원은 X-Agent-Token 헤더만). */
function identityQuery(identity: Identity): Query {
  return identity.kind === "telegram" ? { telegramUserId: identity.tg } : {};
}

function identityBody(identity: Identity): Record<string, unknown> {
  return identity.kind === "telegram" ? { telegramUserId: Number(identity.tg) } : {};
}

function agentTokenOf(identity: Identity): string | undefined {
  return identity.kind === "token" ? identity.token : undefined;
}

// 발신자 신원(요청 헤더)으로 고정된 도구 세트를 가진 MCP 서버를 요청마다 생성(stateless)
function buildServer(identity: Identity): McpServer {
  const server = new McpServer({ name: "family-os", version: "0.1.0" });
  const agentToken = agentTokenOf(identity);

  server.registerTool(
    "ledger_lookup",
    {
      description:
        "가계부 계좌·카테고리 조회. 거래 등록 전 계좌 이름→accountId 매핑에 사용. " +
        "accounts[].usable.expense.ok 가 true 인 계좌만 지출에 쓸 수 있다(수입: usable.income, 이체: usable.transferSource/transferTarget). " +
        "categories[].type 은 EXPENSE/INCOME.",
      inputSchema: {},
    },
    async () =>
      ok(await callApi("GET", "/integrations/telegram/ledger-lookup", {
        query: identityQuery(identity),
        agentToken,
      })),
  );

  server.registerTool(
    "ledger_add",
    {
      description: "가계부 거래 등록 (source=TELEGRAM 강제). EXPENSE=source만/INCOME=target만/TRANSFER=둘 다. " +
        "계좌 ID를 추측하지 말고 ledger_lookup 결과를 쓴다. 422 details.reason=ACCOUNT_NOT_USABLE 이면 다른 계좌를 사용자에게 확인.",
      inputSchema: {
        transactionType: z.enum(["EXPENSE", "INCOME", "TRANSFER"]),
        amount: z.number().positive(),
        currency: z.string().optional(),
        sourceAccountId: z.number().optional(),
        targetAccountId: z.number().optional(),
        categoryId: z.number().optional(),
        subjectPersonId: z.number().optional().describe("이 거래의 대상 인물(subject) person id — 단일. 예: 자녀 용돈 기록 시 그 자녀의 person id"),
        visibility: z.enum(["PRIVATE", "PARENTS", "FAMILY"]),
        occurredAt: z.string().describe("ISO-8601 UTC"),
        memo: z.string().optional(),
        collectionId: z.number().optional().describe("이 거래를 묶을 Collection(모음) id"),
        tagIds: z.array(z.number()).optional().describe("태그 ID 목록(기존 태그 참조, alive 검증은 백엔드가 수행)"),
      },
    },
    async (args) =>
      ok(await callApi("POST", "/integrations/telegram/transactions", {
        body: { ...identityBody(identity), transaction: args },
        agentToken,
      })),
  );

  server.registerTool(
    "ledger_search",
    {
      description: "가계부 거래 전체기간 검색(memo 자유텍스트 부분일치). 통계가 아닌 개별 거래 목록(최신순 최대 20건) 반환.",
      inputSchema: {
        q: z.string().describe("memo 부분일치 검색어(대소문자 무시)"),
        from: z.string().optional().describe("ISO-8601 UTC"),
        to: z.string().optional().describe("ISO-8601 UTC"),
        scope: z.string().optional(),
      },
    },
    async (a) =>
      ok(await callApi("GET", "/integrations/telegram/transactions", {
        query: { ...identityQuery(identity), ...a },
        agentToken,
      })),
  );

  server.registerTool(
    "ledger_stats",
    {
      description: "가계부 통계 조회 (TRANSFER 제외, 서버 집계).",
      inputSchema: {
        from: z.string().optional().describe("ISO-8601 UTC"),
        to: z.string().optional().describe("ISO-8601 UTC"),
        scope: z.string().optional(),
      },
    },
    async (a) =>
      ok(await callApi("GET", "/integrations/telegram/query", {
        query: { ...identityQuery(identity), ...a },
        agentToken,
      })),
  );

  server.registerTool(
    "timeline_get",
    {
      description: "통합 타임라인(지출+일정+기록) 조회.",
      inputSchema: {
        date: z.string().optional().describe("yyyy-MM-dd"),
        from: z.string().optional().describe("yyyy-MM-dd"),
        to: z.string().optional().describe("yyyy-MM-dd"),
      },
    },
    async (a) =>
      ok(await callApi("GET", "/integrations/telegram/timeline", {
        query: { ...identityQuery(identity), ...a },
        agentToken,
      })),
  );

  server.registerTool(
    "schedule_list",
    {
      description: "일정 조회.",
      inputSchema: {
        from: z.string().optional().describe("ISO-8601 UTC"),
        to: z.string().optional().describe("ISO-8601 UTC"),
        type: z.string().optional(),
        scope: z.string().optional().describe("보기 필터(예: PRIVATE/PARENTS/FAMILY 등 — 백엔드 유효값 기준)"),
      },
    },
    async (a) =>
      ok(await callApi("GET", "/integrations/telegram/schedules", {
        query: { ...identityQuery(identity), ...a },
        agentToken,
      })),
  );

  // ── 일정 쓰기: 백엔드 텔레그램 일정 엔드포인트(Phase 3, 구현됨) 호출 ──
  // ScheduleRequest 와 1:1. 이원화: allDay=true → startDate(필수)/endDate, started/ended 금지.
  //                              allDay=false → startedAt(필수)/endedAt, date 금지.
  const scheduleShape = {
    title: z.string(),
    description: z.string().optional(),
    location: z.string().optional(),
    startedAt: z.string().optional().describe("시점일정 시작(ISO-8601 UTC)"),
    endedAt: z.string().optional().describe("시점일정 종료(ISO-8601 UTC)"),
    startDate: z.string().optional().describe("종일일정 시작(yyyy-MM-dd)"),
    endDate: z.string().optional().describe("종일일정 종료(yyyy-MM-dd)"),
    allDay: z.boolean(),
    visibility: z.enum(["PRIVATE", "SHARED_PERSONAL", "PARENTS", "FAMILY"]),
    scheduleType: z.enum(["EVENT", "TODO", "REMINDER"]),
    recurrenceRule: z.string().optional(),
    collectionId: z.number().optional(),
    subjectPersonIds: z.array(z.number()).optional(),
    participantPersonIds: z.array(z.number()).optional(),
  };

  server.registerTool(
    "schedule_create",
    { description: "일정 등록 (백엔드 텔레그램 일정 쓰기 엔드포인트 필요).", inputSchema: scheduleShape },
    async (a) =>
      ok(await callApi("POST", "/integrations/telegram/schedules", {
        body: { ...identityBody(identity), schedule: a },
        agentToken,
      })),
  );

  server.registerTool(
    "schedule_update",
    { description: "일정 수정.", inputSchema: { id: z.number(), ...scheduleShape } },
    async ({ id, ...rest }) =>
      ok(await callApi("PUT", `/integrations/telegram/schedules/${id}`, {
        body: { ...identityBody(identity), schedule: rest },
        agentToken,
      })),
  );

  server.registerTool(
    "schedule_delete",
    { description: "일정 삭제(soft).", inputSchema: { id: z.number() } },
    async ({ id }) =>
      ok(await callApi("DELETE", `/integrations/telegram/schedules/${id}`, {
        body: identityBody(identity),
        agentToken,
      })),
  );

  return server;
}

const app = express();
app.use(express.json());

app.get("/health", (_req, res) => {
  res.json({ status: "UP", service: "family-os-mcp" });
});

app.post("/mcp", async (req, res) => {
  // 신원 우선순위(architecture/23 §3.1): 토큰이 있으면 그것만, 없으면 텔레그램 id(ledger 프로필 호환).
  const agentToken = req.header("X-Agent-Token");
  const tg = req.header("X-Telegram-User-Id");
  let identity: Identity;
  if (agentToken) {
    identity = { kind: "token", token: agentToken };
  } else if (tg) {
    identity = { kind: "telegram", tg };
  } else {
    res.status(401).json({
      jsonrpc: "2.0",
      id: null,
      error: { code: -32001, message: "X-Agent-Token or X-Telegram-User-Id header required" },
    });
    return;
  }
  try {
    const server = buildServer(identity);
    const transport = new StreamableHTTPServerTransport({ sessionIdGenerator: undefined }); // stateless
    res.on("close", () => {
      transport.close();
      server.close();
    });
    await server.connect(transport);
    await transport.handleRequest(req, res, req.body);
  } catch (e) {
    // 토큰 값은 식별자(identity)에 담겨 있지만 e(에러 객체)에는 포함되지 않는다 — 로그에 남기지 않음.
    console.error("[family-os-mcp] error", e);
    if (!res.headersSent) {
      res.status(500).json({ jsonrpc: "2.0", id: null, error: { code: -32603, message: String(e) } });
    }
  }
});

app.listen(PORT, () => {
  console.log(`[family-os-mcp] listening on :${PORT} → ${API_BASE}`);
});
