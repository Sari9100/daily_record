package com.familyos.integration.telegram.security;

import com.familyos.common.context.AuthUser;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import com.familyos.common.error.NotFoundException;
import com.familyos.integration.telegram.entity.TelegramPersonMap;
import com.familyos.integration.telegram.repository.TelegramPersonMapRepository;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.repository.FamilyMembershipRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Hermes 내부 API(architecture/23 §1~3) 행동 주체(actingAs) 결정의 단일 지점.
 *
 * <p>우선순위(§3.1): {@link AgentTokenFilter} 가 {@code X-Agent-Token} 을 검증해 요청 속성에 남겨둔
 * {@link AuthUser} 가 있으면 <b>그것만</b> 쓴다 — 본문/쿼리의 {@code telegramUserId} 는 무시한다(위조 방지:
 * 자기 토큰 + 남의 telegramUserId 를 같이 보내도 토큰의 신원이 이긴다). 없으면 기존 {@code telegramUserId} →
 * {@code telegram_person_map} 경로(ledger 프로필 호환). 둘 다 없으면 400.
 */
@Component
public class TelegramActorResolver {

    private final TelegramPersonMapRepository mapRepository;
    private final FamilyMembershipRepository membershipRepository;
    private final HttpServletRequest request;

    public TelegramActorResolver(TelegramPersonMapRepository mapRepository,
                                 FamilyMembershipRepository membershipRepository,
                                 HttpServletRequest request) {
        this.mapRepository = mapRepository;
        this.membershipRepository = membershipRepository;
        this.request = request;
    }

    public AuthUser resolve(@Nullable Long telegramUserId) {
        AuthUser fromToken = (AuthUser) request.getAttribute(AgentTokenFilter.RESOLVED_USER_ATTR);
        if (fromToken != null) {
            return fromToken;
        }
        if (telegramUserId == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "telegramUserId 또는 X-Agent-Token 중 하나가 필요합니다.");
        }
        TelegramPersonMap map = mapRepository.findByTelegramUserId(telegramUserId)
                .orElseThrow(() -> new NotFoundException("연결된 텔레그램 사용자가 없습니다."));
        FamilyMembership membership = membershipRepository
                .findByFamily_IdAndPerson_Id(map.getFamilyId(), map.getPersonId())
                .orElseThrow(() -> new NotFoundException("구성원 정보를 찾을 수 없습니다."));
        return new AuthUser(map.getPersonId(), null, map.getFamilyId(), membership.getRole());
    }
}
