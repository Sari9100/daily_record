package com.familyos.ledger.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.ledger.dto.AccountRequest;
import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.dto.AccountSpending;
import com.familyos.ledger.service.AccountService;
import com.familyos.ledger.service.TransactionStatisticsService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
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

import java.util.List;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accountService;
    private final TransactionStatisticsService statisticsService;

    public AccountController(AccountService accountService, TransactionStatisticsService statisticsService) {
        this.accountService = accountService;
        this.statisticsService = statisticsService;
    }

    @GetMapping
    public ApiResponse<List<AccountResponse>> list() {
        return ApiResponse.ok(accountService.list());
    }

    /** [UX-4] 계좌별 이번 달 지출(W2). 리터럴 경로이므로 `/{id}`보다 먼저 매칭된다. */
    @GetMapping("/spending")
    public ApiResponse<List<AccountSpending>> spending(@RequestParam(required = false) @Nullable String month) {
        return ApiResponse.ok(statisticsService.spendingByAccount(month));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AccountResponse> create(@Valid @RequestBody AccountRequest request) {
        return ApiResponse.ok(accountService.create(request));
    }

    @PutMapping("/{id}")
    public ApiResponse<AccountResponse> update(@PathVariable Long id,
                                               @Valid @RequestBody AccountRequest request) {
        return ApiResponse.ok(accountService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        accountService.delete(id);
        return ApiResponse.ok();
    }
}
