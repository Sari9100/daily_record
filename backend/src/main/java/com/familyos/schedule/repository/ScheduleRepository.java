package com.familyos.schedule.repository;

import com.familyos.common.domain.Visibility;
import com.familyos.schedule.entity.Schedule;
import com.familyos.schedule.entity.ScheduleType;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {

    Optional<Schedule> findByIdAndFamilyId(Long id, Long familyId);

    /**
     * 구글 동기화 upsert 용 — google_event_id 로 기존 일정 매칭.
     * @deprecated {@code @SoftDelete} 필터가 자동 적용돼 soft-delete 된 일정을 놓친다(로컬
     * 삭제 후 구글 쪽 변경이 들어오면 중복 생성 유발 — problems/01_technical_debt_and_risks.md
     * P1-4). {@link com.familyos.integration.google.service.GoogleSyncService#applyEvent}는
     * {@link #findByGoogleEventIdAndFamilyIdIncludingDeleted}를 사용한다. 다른 호출부가 생기지
     * 않는 한 이 메서드는 실사용되지 않는다.
     */
    @Deprecated
    Optional<Schedule> findByGoogleEventIdAndFamilyId(String googleEventId, Long familyId);

    /**
     * google_event_id 로 기존 일정 매칭 — soft-delete 여부와 무관하게 조회(네이티브, 필터 미적용).
     * 구글 동기화 유입 처리(GoogleSyncService.applyEvent)는 로컬에서 이미 삭제된 일정이라도
     * 같은 google_event_id 로 다시 들어올 수 있으므로 반드시 이 메서드를 써야 중복 생성을
     * 막을 수 있다.
     */
    @Query(value = "SELECT * FROM schedule WHERE google_event_id = :googleEventId AND family_id = :familyId",
            nativeQuery = true)
    Optional<Schedule> findByGoogleEventIdAndFamilyIdIncludingDeleted(@Param("googleEventId") String googleEventId,
                                                                       @Param("familyId") Long familyId);

    /** 우리→구글 전송 대기(PENDING) 목록 — 작성자 본인 것만 자신의 구글 캘린더로. */
    List<Schedule> findByFamilyIdAndCreatedByAndSyncStatus(Long familyId, Long createdBy,
                                                           com.familyos.schedule.entity.SyncStatus syncStatus);

    /**
     * 삭제 전송 대상 — soft-delete 되었지만 구글엔 아직 살아있는(google_event_id 보유) PENDING 일정.
     * {@code @SoftDelete} 가 deleted_at IS NULL 을 자동 부가해 일반 조회로는 안 잡히므로 네이티브로 deleted_at IS NOT NULL 을 직접 명시.
     * family_id 격리도 WHERE 에 직접 명시(네이티브는 필터 미적용).
     */
    @Query(value = """
            SELECT * FROM schedule
            WHERE family_id = :familyId
              AND created_by = :personId
              AND sync_status = 'PENDING'
              AND google_event_id IS NOT NULL
              AND deleted_at IS NOT NULL
            """, nativeQuery = true)
    List<Schedule> findDeletedPendingForGoogle(@Param("familyId") Long familyId, @Param("personId") Long personId);

    /**
     * 삭제 전송 완료 표시 — 삭제된 행이라 JPA 더티체킹 대신 네이티브 UPDATE 로 sync_status 만 전이.
     * family_id 를 WHERE 에 명시해, 이 메서드가 향후 다른 곳에서 재사용되더라도 family-scope
     * 검증 없이 임의 PK를 업데이트할 수 없도록 한다(problems/01_technical_debt_and_risks.md P1-1).
     */
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = "UPDATE schedule SET sync_status = 'SYNCED', last_synced_at = :now WHERE id = :id AND family_id = :familyId", nativeQuery = true)
    void markDeletionPushed(@Param("id") Long id, @Param("familyId") Long familyId, @Param("now") Instant now);

    /**
     * 권한 범위 내 일정 목록 — visibility 를 DB WHERE 에서 필터.
     * SHARED_PERSONAL 은 작성자 또는 subject 지정자에게만(EXISTS 서브쿼리).
     * 기간 필터는 시점일정(started_at) / 종일일정(start_date) 이원 처리.
     */
    @Query("""
            select t from Schedule t
            where t.familyId = :familyId
              and (:type is null or t.scheduleType = :type)
              and (:scopeVisibility is null or t.visibility = :scopeVisibility)
              and (
                    (t.allDay = false
                        and (:from is null or t.startedAt >= :from)
                        and (:to is null or t.startedAt <= :to))
                    or (t.allDay = true
                        and (:fromDate is null or t.startDate >= :fromDate)
                        and (:toDate is null or t.startDate <= :toDate))
                  )
              and (:q is null or :q = ''
                    or lower(t.title) like lower(concat('%', :q, '%'))
                    or lower(t.description) like lower(concat('%', :q, '%'))
                    or lower(t.location) like lower(concat('%', :q, '%')))
              and (
                    t.visibility = com.familyos.common.domain.Visibility.FAMILY
                    or (t.visibility = com.familyos.common.domain.Visibility.PARENTS and :isParent = true)
                    or (t.visibility = com.familyos.common.domain.Visibility.PRIVATE and t.createdBy = :personId)
                    or (t.visibility = com.familyos.common.domain.Visibility.SHARED_PERSONAL
                        and (t.createdBy = :personId
                             or exists (select s.id from ScheduleSubject s
                                        where s.scheduleId = t.id
                                          and s.familyId = :familyId
                                          and s.personId = :personId)))
                  )
            order by t.startDate asc, t.startedAt asc
            """)
    List<Schedule> search(@Param("familyId") Long familyId,
                          @Param("personId") Long personId,
                          @Param("isParent") boolean isParent,
                          @Param("type") @Nullable ScheduleType type,
                          @Param("scopeVisibility") @Nullable Visibility scopeVisibility,
                          @Param("from") @Nullable Instant from,
                          @Param("to") @Nullable Instant to,
                          @Param("fromDate") @Nullable LocalDate fromDate,
                          @Param("toDate") @Nullable LocalDate toDate,
                          @Param("q") @Nullable String q);
}
