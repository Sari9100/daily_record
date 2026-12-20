package com.familyos.push.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonSettingRepository;
import com.familyos.push.PushPayload;
import com.familyos.push.config.PushVapidProperties;
import com.familyos.push.repository.PushSubscriptionRepository;
import com.familyos.timeline.dto.TimelineResponse;
import com.familyos.timeline.service.TimelineService;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * [P9·P10] 08:00~09:59(KST) 사이 1분마다 — 구독이 1개 이상 있는 사람마다, 설정이 켜져 있고 오늘
 * 아직 처리하지 않았으면 그 사람 권한으로 오늘 일정을 조회해 있으면 푸시, 없으면 보내지 않고 "처리함"만
 * 기록한다. 대상 선정을 {@code person_setting} 테이블이 아니라 {@code push_subscription}(실제 구독이
 * 있는 사람)에서 시작한다 — lazy 생성 관례(PersonSettingService 문서)상 설정을 한 번도 안 건드린
 * 사람은 {@code person_setting} 행 자체가 없어 "notify_daily_brief=1인 행"으로는 못 찾기 때문이다
 * (기본값이 켜짐이라 설정 화면을 아예 안 열어본 사람도 대상이어야 한다).
 *
 * <p>알림 행(벨)은 만들지 않는다(P9) — 푸시만 {@link PushSendService}로 바로 보낸다.
 */
@Component
public class DailyBriefJob {

    private static final Logger log = LoggerFactory.getLogger(DailyBriefJob.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final int MAX_LINES = 4;

    private final PushSubscriptionRepository subscriptionRepository;
    private final PersonSettingRepository settingRepository;
    private final FamilyMembershipRepository membershipRepository;
    private final TimelineService timelineService;
    private final PushSendService pushSendService;
    private final PushVapidProperties vapidProperties;

    public DailyBriefJob(PushSubscriptionRepository subscriptionRepository, PersonSettingRepository settingRepository,
                         FamilyMembershipRepository membershipRepository, TimelineService timelineService,
                         PushSendService pushSendService, PushVapidProperties vapidProperties) {
        this.subscriptionRepository = subscriptionRepository;
        this.settingRepository = settingRepository;
        this.membershipRepository = membershipRepository;
        this.timelineService = timelineService;
        this.pushSendService = pushSendService;
        this.vapidProperties = vapidProperties;
    }

    @Scheduled(cron = "0 * 8-9 * * *", zone = "Asia/Seoul")
    public void run() {
        if (!vapidProperties.isEnabled()) {
            return;
        }
        LocalDate today = LocalDate.now(KST);
        for (Long personId : subscriptionRepository.findDistinctPersonIds()) {
            try {
                processPerson(personId, today);
            } catch (RuntimeException e) {
                log.warn("08:00 오늘 일정 처리 실패: personId={}", personId, e);
            } finally {
                FamilyContext.clear();
            }
        }
    }

    private void processPerson(Long personId, LocalDate today) {
        PersonSetting setting = settingRepository.findByPersonId(personId).orElse(null);
        boolean notifyOn = setting == null || setting.isNotifyDailyBrief();
        LocalDate sentOn = setting == null ? null : setting.getDailyBriefSentOn();
        if (!notifyOn || today.equals(sentOn)) {
            return;
        }

        FamilyMembership membership = membershipRepository.findByPerson_Id(personId).stream().findFirst().orElse(null);
        if (membership == null) {
            return; // 방어적 — 멤버십 없는 person_id는 있을 수 없지만.
        }
        Long familyId = membership.getFamily().getId();
        FamilyRole role = membership.getRole();

        List<TimelineResponse.TimelineItem> scheduleItems = actingAs(personId, familyId, role, () ->
                timelineService.timeline(today, null, null).days().stream()
                        .flatMap(d -> d.items().stream())
                        .filter(i -> "SCHEDULE".equals(i.type()))
                        .toList());

        if (!scheduleItems.isEmpty()) {
            pushSendService.sendToPerson(familyId, personId, briefPayload(today, scheduleItems));
        }

        PersonSetting toSave = setting != null ? setting : new PersonSetting(personId, DetailLevel.FULL);
        toSave.markDailyBriefSent(today);
        settingRepository.save(toSave);
    }

    /** {@code AgentApiService.actingAs}와 같은 패턴 — 행동 주체를 세팅해 action을 실행하고 원래대로 되돌린다. */
    private <T> T actingAs(Long personId, Long familyId, FamilyRole role, Supplier<T> action) {
        AuthUser previous = FamilyContext.getOrNull();
        FamilyContext.set(new AuthUser(personId, 0L, familyId, role));
        try {
            return action.get();
        } finally {
            if (previous != null) {
                FamilyContext.set(previous);
            } else {
                FamilyContext.clear();
            }
        }
    }

    /** [P10] title "📅 오늘 일정 {n}건", 한 줄에 하나씩 최대 4줄, 5건 이상이면 마지막 줄 "외 {n-4}건". */
    private PushPayload briefPayload(LocalDate today, List<TimelineResponse.TimelineItem> items) {
        List<String> lines = items.stream().map(this::formatItem).toList();
        List<String> bodyLines;
        if (lines.size() <= MAX_LINES) {
            bodyLines = lines;
        } else {
            bodyLines = new ArrayList<>(lines.subList(0, MAX_LINES));
            bodyLines.add("외 " + (lines.size() - MAX_LINES) + "건");
        }
        String title = "📅 오늘 일정 " + items.size() + "건";
        String body = String.join("\n", bodyLines);
        return new PushPayload(title, body, "/calendar", "daily-" + today);
    }

    private String formatItem(TimelineResponse.TimelineItem item) {
        String title = itemTitle(item);
        return item.time() != null ? item.time() + " " + title : "종일 " + title;
    }

    private String itemTitle(TimelineResponse.TimelineItem item) {
        @Nullable String t = item.title();
        return t != null && !t.isBlank() ? t : "(제목 없음)";
    }
}
