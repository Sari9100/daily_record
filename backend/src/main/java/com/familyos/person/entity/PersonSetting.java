package com.familyos.person.entity;

import com.familyos.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

/**
 * 개인별 표시 설정. family_id 없음.
 * lazy 생성 — 행이 없으면 기본값(FULL/화면별 CALENDAR, shareLedgerWithParents=true, memberColor=null)으로
 * 간주, PUT 최초 시 upsert.
 */
@Entity
@Table(name = "person_setting")
public class PersonSetting extends BaseEntity {

    @Column(name = "person_id", nullable = false, updatable = false)
    private Long personId;

    @Enumerated(EnumType.STRING)
    @Column(name = "shared_schedule_detail_level", nullable = false)
    private DetailLevel sharedScheduleDetailLevel = DetailLevel.FULL;

    @Enumerated(EnumType.STRING)
    @Column(name = "ledger_default_view", nullable = false)
    private ViewMode ledgerDefaultView = ViewMode.CALENDAR;

    @Enumerated(EnumType.STRING)
    @Column(name = "schedule_default_view", nullable = false)
    private ViewMode scheduleDefaultView = ViewMode.CALENDAR;

    @Enumerated(EnumType.STRING)
    @Column(name = "diary_default_view", nullable = false)
    private ViewMode diaryDefaultView = ViewMode.CALENDAR;

    /** 자녀의 부모 자동 열람(R3, S2). 부모 행에서는 의미 없음. 기본 공개. */
    @Column(name = "share_ledger_with_parents", nullable = false)
    private boolean shareLedgerWithParents = true;

    /** 구성원 색 — 본인이 명시적으로 고른 값(S2). null = 기본 배정(MemberColorResolver). */
    @Enumerated(EnumType.STRING)
    @Column(name = "member_color")
    private @Nullable MemberColor memberColor;

    /** 통계 기본 기준(S4, V10). null = 역할 기본값(부모 ACCOUNT_OWNER, 자녀 ACTOR) — PersonSettingService.resolveStatsBasis. */
    @Enumerated(EnumType.STRING)
    @Column(name = "stats_default_basis")
    private @Nullable StatsBasis statsDefaultBasis;

    /** [S5, V12] 공유 계좌 사용 알림(SHARED_ACCOUNT_SPEND) 수신 여부. 기본 켜짐(DB 디폴트 1). */
    @Column(name = "notify_shared_spend", nullable = false)
    private boolean notifySharedSpend = true;

    /** [S5, V12] 위 알림의 금액 하한(원) — null이면 하한 없음(모두 알림). LIMIT_* 경고는 이 설정과 무관(N7). */
    @Column(name = "notify_min_amount")
    private @Nullable Long notifyMinAmount;

    protected PersonSetting() {
    }

    public PersonSetting(Long personId, DetailLevel sharedScheduleDetailLevel) {
        this.personId = personId;
        this.sharedScheduleDetailLevel = sharedScheduleDetailLevel;
    }

    public Long getPersonId() {
        return personId;
    }

    public DetailLevel getSharedScheduleDetailLevel() {
        return sharedScheduleDetailLevel;
    }

    public void changeSharedScheduleDetailLevel(DetailLevel level) {
        this.sharedScheduleDetailLevel = level;
    }

    public ViewMode getLedgerDefaultView() {
        return ledgerDefaultView;
    }

    public ViewMode getScheduleDefaultView() {
        return scheduleDefaultView;
    }

    public ViewMode getDiaryDefaultView() {
        return diaryDefaultView;
    }

    public void changeLedgerDefaultView(ViewMode mode) {
        this.ledgerDefaultView = mode;
    }

    public void changeScheduleDefaultView(ViewMode mode) {
        this.scheduleDefaultView = mode;
    }

    public void changeDiaryDefaultView(ViewMode mode) {
        this.diaryDefaultView = mode;
    }

    public boolean isShareLedgerWithParents() {
        return shareLedgerWithParents;
    }

    public void changeShareLedgerWithParents(boolean shareLedgerWithParents) {
        this.shareLedgerWithParents = shareLedgerWithParents;
    }

    public @Nullable MemberColor getMemberColor() {
        return memberColor;
    }

    public void changeMemberColor(@Nullable MemberColor memberColor) {
        this.memberColor = memberColor;
    }

    public @Nullable StatsBasis getStatsDefaultBasis() {
        return statsDefaultBasis;
    }

    public void changeStatsDefaultBasis(@Nullable StatsBasis statsDefaultBasis) {
        this.statsDefaultBasis = statsDefaultBasis;
    }

    public boolean isNotifySharedSpend() {
        return notifySharedSpend;
    }

    public @Nullable Long getNotifyMinAmount() {
        return notifyMinAmount;
    }

    /** [S5 N13] PUT /me/settings/notifications — 전체 교체. */
    public void changeNotificationSettings(boolean notifySharedSpend, @Nullable Long notifyMinAmount) {
        this.notifySharedSpend = notifySharedSpend;
        this.notifyMinAmount = notifyMinAmount;
    }
}
