package com.familyos.integration.agent.dto;

import com.familyos.ledger.dto.AccountResponse;
import com.familyos.ledger.dto.CategoryResponse;

import java.util.List;

/**
 * Hermes 용: 이 사용자가 볼 수 있는 계좌(usable 포함) + 가족 카테고리 + 구성원(S4-H, H3).
 * 추측 탐색(accountId 1,2,3…) 대체. {@code members} 는 "{배우자} 계좌에서 얼마" 같은 질문에서
 * 이름→personId 매핑용이다 — 이메일 등 다른 개인정보는 담지 않는다.
 */
public record AgentLedgerLookupResponse(
        List<AccountResponse> accounts,
        List<CategoryResponse> categories,
        List<Member> members) {

    public record Member(Long personId, String name, String role) {
    }
}
