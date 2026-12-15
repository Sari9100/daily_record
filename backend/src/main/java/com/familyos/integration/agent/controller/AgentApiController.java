package com.familyos.integration.agent.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.integration.agent.dto.AgentLedgerLookupResponse;
import com.familyos.integration.agent.dto.AgentTransactionRequest;
import com.familyos.integration.agent.service.AgentApiService;
import com.familyos.ledger.dto.StatisticsResponse;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.schedule.dto.ScheduleResponse;
import com.familyos.schedule.entity.ScheduleType;
import com.familyos.timeline.dto.TimelineResponse;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Hermes 내부 API. 사용자 JWT 가 아니라 서비스 토큰({@code X-Service-Token})으로 인증
 * ({@code HermesServiceTokenFilter}). 행동 주체는 {@code X-Agent-Token} 으로만 결정된다
 * ({@code AgentActorResolver}, C-4 §3.1 — 옛 telegramUserId 경로는 없앴다).
 */
@RestController
@RequestMapping("/api/v1/integrations/agent")
public class AgentApiController {

    private final AgentApiService agentApiService;

    public AgentApiController(AgentApiService agentApiService) {
        this.agentApiService = agentApiService;
    }

    /** 거래 등록(텍스트/영수증 파싱 후 확인 게이트를 거친 결과). source=TELEGRAM 강제. */
    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TransactionResponse> registerTransaction(@Valid @RequestBody AgentTransactionRequest request) {
        return ApiResponse.ok(agentApiService.registerTransaction(request.transaction()));
    }

    /**
     * 조회 질의(통계). 예: "이번 달 식비 얼마?" → from/to 범위 집계.
     * {@code basis}·{@code memberId}(S4-H, H1·H2) — 비어 있으면 앱과 같은 사용자 설정 기준.
     */
    @GetMapping("/query")
    public ApiResponse<StatisticsResponse> query(
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(required = false) @Nullable String scope,
            @RequestParam(required = false) @Nullable String basis,
            @RequestParam(required = false) @Nullable Long memberId) {
        return ApiResponse.ok(agentApiService.statistics(from, to, scope, basis, memberId));
    }

    /** 거래 검색(개별 목록, memo 자유텍스트). 예: "스타벅스 거래 찾아줘". 통계가 아닌 목록. */
    @GetMapping("/transactions")
    public ApiResponse<List<TransactionResponse>> searchTransactions(
            @RequestParam String q,
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(required = false) @Nullable String scope) {
        return ApiResponse.ok(agentApiService.searchTransactions(q, from, to, scope));
    }

    /** 통합 타임라인. 예: "오늘 타임라인" → date, "이번 주" → from/to (날짜). */
    @GetMapping("/timeline")
    public ApiResponse<TimelineResponse> timeline(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate to) {
        return ApiResponse.ok(agentApiService.timeline(date, from, to));
    }

    /** 일정. 예: "내일 일정?" → from/to(시점) 범위. */
    @GetMapping("/schedules")
    public ApiResponse<List<ScheduleResponse>> schedules(
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(required = false) @Nullable ScheduleType type,
            @RequestParam(required = false) @Nullable String scope) {
        return ApiResponse.ok(agentApiService.schedules(from, to, type, scope));
    }

    /** 계좌·카테고리 조회(Hermes 계좌 매핑용). 거래 등록 전에 이름→id 매핑과 사용 가능 여부 확인. */
    @GetMapping("/ledger-lookup")
    public ApiResponse<AgentLedgerLookupResponse> ledgerLookup() {
        return ApiResponse.ok(agentApiService.ledgerLookup());
    }
}
