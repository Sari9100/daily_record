package com.familyos.ledger.controller;

import com.familyos.common.web.ApiResponse;
import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.dto.GrantRequest;
import com.familyos.ledger.dto.GrantUsage;
import com.familyos.ledger.service.AccountGrantService;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 계좌 공유(architecture/25 §3.3) + [S7] 월 한도 조회(architecture/28 §1.3).
 * 클래스 레벨 공통 경로 없이 메서드마다 전체 경로를 쓴다 — {@code .../grants/{personId}}와
 * {@code .../limits}가 형제 경로라 공통 접두사로 묶을 수 없다.
 */
@RestController
public class AccountGrantController {

    private final AccountGrantService grantService;

    public AccountGrantController(AccountGrantService grantService) {
        this.grantService = grantService;
    }

    @PutMapping("/api/v1/accounts/{accountId}/grants/{personId}")
    public ApiResponse<AccountResponse> put(@PathVariable Long accountId, @PathVariable Long personId,
                                            @Valid @RequestBody GrantRequest request) {
        return ApiResponse.ok(grantService.put(accountId, personId, request));
    }

    @DeleteMapping("/api/v1/accounts/{accountId}/grants/{personId}")
    public ApiResponse<AccountResponse> delete(@PathVariable Long accountId, @PathVariable Long personId) {
        return ApiResponse.ok(grantService.delete(accountId, personId));
    }

    /** 관리 권한(소유자·생성자·공용 계좌 부모) → 전체 grant. grantee → 본인 줄만. 그 외 404. */
    @GetMapping("/api/v1/accounts/{accountId}/limits")
    public ApiResponse<List<GrantUsage>> limits(@PathVariable Long accountId,
                                                @RequestParam(required = false) @Nullable String month) {
        return ApiResponse.ok(grantService.limits(accountId, month));
    }
}
