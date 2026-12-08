package com.familyos.ledger.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.dto.GrantRequest;
import com.familyos.ledger.service.AccountGrantService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 계좌 공유(architecture/25 §3.3). 생성·수정·해제 모두 소유자(부모)만. */
@RestController
@RequestMapping("/api/v1/accounts/{accountId}/grants")
public class AccountGrantController {

    private final AccountGrantService grantService;

    public AccountGrantController(AccountGrantService grantService) {
        this.grantService = grantService;
    }

    @PutMapping("/{personId}")
    public ApiResponse<AccountResponse> put(@PathVariable Long accountId, @PathVariable Long personId,
                                            @Valid @RequestBody GrantRequest request) {
        return ApiResponse.ok(grantService.put(accountId, personId, request));
    }

    @DeleteMapping("/{personId}")
    public ApiResponse<AccountResponse> delete(@PathVariable Long accountId, @PathVariable Long personId) {
        return ApiResponse.ok(grantService.delete(accountId, personId));
    }
}
