package com.familyos.integration.telegram.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.integration.telegram.dto.TelegramLedgerLookupResponse;
import com.familyos.integration.telegram.dto.TelegramTransactionRequest;
import com.familyos.integration.telegram.service.TelegramService;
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
 * ({@code HermesServiceTokenFilter}). 행동 주체는 {@code X-Agent-Token}(있으면 우선, architecture/23 §3.1)
 * 또는 본문/파라미터의 telegramUserId 로 결정된다({@code TelegramActorResolver}).
 */
@RestController
@RequestMapping("/api/v1/integrations/telegram")
public class TelegramController {

    private final TelegramService telegramService;

    public TelegramController(TelegramService telegramService) {
        this.telegramService = telegramService;
    }

    /** 거래 등록(텍스트/영수증 파싱 후 확인 게이트를 거친 결과). source=TELEGRAM 강제. */
    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TransactionResponse> registerTransaction(@Valid @RequestBody TelegramTransactionRequest request) {
        return ApiResponse.ok(telegramService.registerTransaction(request.telegramUserId(), request.transaction()));
    }

    /** 조회 질의(통계). 예: "이번 달 식비 얼마?" → from/to 범위 집계. */
    @GetMapping("/query")
    public ApiResponse<StatisticsResponse> query(
            @RequestParam(required = false) @Nullable Long telegramUserId,
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(required = false) @Nullable String scope) {
        return ApiResponse.ok(telegramService.statistics(telegramUserId, from, to, scope));
    }

    /** 거래 검색(개별 목록, memo 자유텍스트). 예: "스타벅스 거래 찾아줘". 통계가 아닌 목록. */
    @GetMapping("/transactions")
    public ApiResponse<List<TransactionResponse>> searchTransactions(
            @RequestParam(required = false) @Nullable Long telegramUserId,
            @RequestParam String q,
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(required = false) @Nullable String scope) {
        return ApiResponse.ok(telegramService.searchTransactions(telegramUserId, q, from, to, scope));
    }

    /** 통합 타임라인. 예: "오늘 타임라인" → date, "이번 주" → from/to (날짜). */
    @GetMapping("/timeline")
    public ApiResponse<TimelineResponse> timeline(
            @RequestParam(required = false) @Nullable Long telegramUserId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate to) {
        return ApiResponse.ok(telegramService.timeline(telegramUserId, date, from, to));
    }

    /** 일정. 예: "내일 일정?" → from/to(시점) 범위. */
    @GetMapping("/schedules")
    public ApiResponse<List<ScheduleResponse>> schedules(
            @RequestParam(required = false) @Nullable Long telegramUserId,
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(required = false) @Nullable ScheduleType type,
            @RequestParam(required = false) @Nullable String scope) {
        return ApiResponse.ok(telegramService.schedules(telegramUserId, from, to, type, scope));
    }

    /** 계좌·카테고리 조회(Hermes 계좌 매핑용). 거래 등록 전에 이름→id 매핑과 사용 가능 여부 확인. */
    @GetMapping("/ledger-lookup")
    public ApiResponse<TelegramLedgerLookupResponse> ledgerLookup(
            @RequestParam(required = false) @Nullable Long telegramUserId) {
        return ApiResponse.ok(telegramService.ledgerLookup(telegramUserId));
    }
}
