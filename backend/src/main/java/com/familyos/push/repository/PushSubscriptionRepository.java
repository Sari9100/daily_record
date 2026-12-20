package com.familyos.push.repository;

import com.familyos.push.entity.PushSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {

    Optional<PushSubscription> findByEndpointHash(String endpointHash);

    /** [P6·P9] 알림을 보낼 때 받는 사람의 구독 전부 — 다른 가족으로는 가지 않도록 family_id도 같이 건다. */
    List<PushSubscription> findByFamilyIdAndPersonId(Long familyId, Long personId);

    /** [P9] 08:00 작업의 대상 후보 — "구독이 1개 이상 있는 사람"(family 무관, 중복 제거). */
    @Query("select distinct p.personId from PushSubscription p")
    List<Long> findDistinctPersonIds();
}
