package com.familyos.integration.telegram.dto;

import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.dto.CategoryResponse;

import java.util.List;

/** Hermes 용: 이 사용자가 볼 수 있는 계좌(usable 포함) + 가족 카테고리. 추측 탐색(accountId 1,2,3…) 대체. */
public record TelegramLedgerLookupResponse(List<AccountResponse> accounts, List<CategoryResponse> categories) {
}
