package com.familyos.notification.repository;

import com.familyos.notification.entity.Notification;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * S5(architecture/35) 알림 조회/생성 지원. {@code @SQLRestriction("deleted_at IS NULL")}이 모든
 * 쿼리에 자동 적용되므로, 아래 조건들은 N12의 "본인·visible_after·읽음" 조건만 추가로 명시한다.
 */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** [N12] cursor(마지막 id)·unread 필터를 더한 본인 목록, id 내림차순. */
    @Query("""
            select n from Notification n
            where n.familyId = :familyId and n.recipientPersonId = :personId
              and n.visibleAfter <= :now
              and (:cursor is null or n.id < :cursor)
              and (:unreadOnly = false or n.readAt is null)
            order by n.id desc
            """)
    List<Notification> findVisible(@Param("familyId") Long familyId, @Param("personId") Long personId,
                                   @Param("now") Instant now, @Param("cursor") @Nullable Long cursor,
                                   @Param("unreadOnly") boolean unreadOnly, Pageable pageable);

    long countByFamilyIdAndRecipientPersonIdAndVisibleAfterLessThanEqualAndReadAtIsNull(
            Long familyId, Long personId, Instant now);

    /** 단건 — 본인 것이면서 이미 보이는 것만(N12, 그 외는 404로 숨긴다). */
    Optional<Notification> findByIdAndFamilyIdAndRecipientPersonIdAndVisibleAfterLessThanEqual(
            Long id, Long familyId, Long personId, Instant now);

    /** [N12] read-all 대상 — 본인의 보이는 미읽음 전체. */
    List<Notification> findByFamilyIdAndRecipientPersonIdAndVisibleAfterLessThanEqualAndReadAtIsNull(
            Long familyId, Long personId, Instant now);

    /** [N7] dedupe 사전 확인. */
    boolean existsByRecipientPersonIdAndDedupeKey(Long recipientPersonId, String dedupeKey);

    /** [N8] 그 거래의 "아직 안 보이는" 알림 — 실행 취소 대상. */
    List<Notification> findByFamilyIdAndTransactionIdAndVisibleAfterGreaterThan(
            Long familyId, Long transactionId, Instant now);

    /** 테스트 전용 — visible_after 와 무관하게(아직 안 보이는 것 포함) 그 사람의 alive 알림 전체. */
    List<Notification> findByFamilyIdAndRecipientPersonId(Long familyId, Long recipientPersonId);

    /** [N-4a P6] 디스패처 대상 — 아직 안 보낸 것 중 이미 보이는 것만, 오래된 순으로 최대 batch 건. */
    @Query("""
            select n from Notification n
            where n.pushedAt is null and n.visibleAfter <= :now
            order by n.visibleAfter asc, n.id asc
            """)
    List<Notification> findDueForPush(@Param("now") Instant now, Pageable pageable);
}
