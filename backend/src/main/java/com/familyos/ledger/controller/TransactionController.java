package com.familyos.ledger.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.common.web.PageResponse;
import com.familyos.ledger.dto.DayExpense;
import com.familyos.ledger.dto.LinkTransactionsToCollectionRequest;
import com.familyos.ledger.dto.StatisticsResponse;
import com.familyos.ledger.dto.TransactionRequest;
import com.familyos.ledger.dto.TransactionResponse;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.history.TransactionHistoryService;
import com.familyos.ledger.history.dto.LedgerHistoryResponse;
import com.familyos.ledger.history.dto.TransactionHistoryItemResponse;
import com.familyos.ledger.service.TransactionService;
import com.familyos.ledger.service.TransactionStatisticsService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/transactions")
public class TransactionController {

    private final TransactionService transactionService;
    private final TransactionStatisticsService statisticsService;
    private final TransactionHistoryService historyService;

    public TransactionController(TransactionService transactionService,
                                 TransactionStatisticsService statisticsService,
                                 TransactionHistoryService historyService) {
        this.transactionService = transactionService;
        this.statisticsService = statisticsService;
        this.historyService = historyService;
    }

    /** [S6 H15] 변경 내역 목록. /{id} 보다 먼저 매칭되도록 리터럴 경로(Spring이 리터럴을 우선 매칭). */
    @GetMapping("/history")
    public ApiResponse<List<LedgerHistoryResponse>> historyList(
            @RequestParam(required = false) @Nullable Long cursor,
            @RequestParam(required = false) @Nullable Integer limit) {
        return ApiResponse.ok(historyService.historyList(cursor, limit));
    }

    @GetMapping
    public ApiResponse<PageResponse<TransactionResponse>> list(
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(required = false) @Nullable TransactionType type,
            @RequestParam(required = false) @Nullable Long categoryId,
            @RequestParam(required = false) @Nullable Long collectionId,
            @RequestParam(required = false) @Nullable String scope,
            @RequestParam(required = false) @Nullable String q,
            @RequestParam(required = false) @Nullable String view,
            @RequestParam(required = false) @Nullable Long memberId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(transactionService.list(
                from, to, type, categoryId, collectionId, scope, q, view, memberId, page, size));
    }

    /** 단건 조회. 권한 밖이면 404(존재 숨김). /statistics 보다 뒤에 매칭되도록 리터럴 경로 우선순위 유지. */
    @GetMapping("/{id}")
    public ApiResponse<TransactionResponse> get(@PathVariable Long id) {
        return ApiResponse.ok(transactionService.get(id));
    }

    /**
     * 통계(MyBatis). TRANSFER 제외, 카테고리별/월별 집계. groupBy 는 호환용 파라미터(응답은 항상 전체 구조).
     * /{id} 보다 먼저 매칭되도록 리터럴 경로.
     */
    @GetMapping("/statistics")
    public ApiResponse<StatisticsResponse> statistics(
            @RequestParam(required = false) @Nullable Instant from,
            @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(required = false) @Nullable String groupBy,
            @RequestParam(required = false) @Nullable String scope,
            @RequestParam(required = false) @Nullable String basis,
            @RequestParam(required = false) @Nullable Long memberId) {
        return ApiResponse.ok(statisticsService.statistics(from, to, scope, basis, memberId));
    }

    /** [R-b V8] 날짜별 지출(최대 62일). /{id} 보다 먼저 매칭되도록 리터럴 경로. */
    @GetMapping("/statistics/daily")
    public ApiResponse<List<DayExpense>> dailyExpense(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Nullable String basis) {
        return ApiResponse.ok(statisticsService.expenseByDay(from, to, basis));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TransactionResponse> create(@Valid @RequestBody TransactionRequest request) {
        return ApiResponse.ok(transactionService.create(request));
    }

    /** 가계부 다중선택 → 묶음 일괄연결. */
    @PostMapping("/link-collection")
    public ApiResponse<Integer> linkCollection(@Valid @RequestBody LinkTransactionsToCollectionRequest request) {
        return ApiResponse.ok(transactionService.linkToCollection(request.transactionIds(), request.collectionId()));
    }

    @PutMapping("/{id}")
    public ApiResponse<TransactionResponse> update(@PathVariable Long id,
                                                   @Valid @RequestBody TransactionRequest request) {
        return ApiResponse.ok(transactionService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        transactionService.delete(id);
        return ApiResponse.ok();
    }

    /** [S6 H11] 삭제 복원. 작성자 또는 H2 소유자, 30일 이내. */
    @PostMapping("/{id}/restore")
    public ApiResponse<TransactionResponse> restore(@PathVariable Long id) {
        return ApiResponse.ok(transactionService.restore(id));
    }

    /** [S6 H14] 단건 변경 이력. 작성자 또는 소유자만, 삭제된 거래도 조회된다. */
    @GetMapping("/{id}/history")
    public ApiResponse<List<TransactionHistoryItemResponse>> history(@PathVariable Long id) {
        return ApiResponse.ok(historyService.historyFor(id));
    }
}
