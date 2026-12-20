package com.familyos.push;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.domain.Visibility;
import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.person.repository.PersonSettingRepository;
import com.familyos.push.entity.PushKind;
import com.familyos.push.entity.PushSubscription;
import com.familyos.push.repository.PushSubscriptionRepository;
import com.familyos.push.service.DailyBriefJob;
import com.familyos.push.service.WebPushSender;
import com.familyos.schedule.dto.ScheduleRequest;
import com.familyos.schedule.entity.ScheduleType;
import com.familyos.schedule.service.ScheduleService;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** architecture/45 §4 — DailyBriefJob(08:00 오늘 일정) 통합. HTTP 전송은 {@code @MockitoBean}으로 바꿔친다. */
@SpringBootTest(properties = {
        "familyos.push.vapid.public-key=BLMZOutZMcAvWM9kDAIZiBzvgZhIEf05JK9DVE4jVO6HKP-BFTl",
        "familyos.push.vapid.private-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        "familyos.push.vapid.subject=mailto:test@example.com"
})
class DailyBriefJobIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @MockitoBean
    WebPushSender sender;

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired PersonSettingRepository settingRepository;
    @Autowired PushSubscriptionRepository subscriptionRepository;
    @Autowired ScheduleService scheduleService;
    @Autowired DailyBriefJob dailyBriefJob;

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private Long newPersonInFamily(Long familyId, String name) {
        Long personId = personRepository.saveAndFlush(new Person(name, null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        Person person = personRepository.findById(personId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, person, FamilyRole.PARENT, Instant.now()));
        return personId;
    }

    private void subscribe(Long familyId, Long personId, String suffix) {
        subscriptionRepository.saveAndFlush(new PushSubscription(familyId, personId, PushKind.WEB,
                "https://push.example.net/send/" + suffix, "hash-" + suffix, "p256dh-" + suffix, "auth-" + suffix, "ua"));
    }

    private void createTodaySchedule(Long familyId, Long authorPersonId, Visibility visibility, String title) {
        FamilyContext.set(new AuthUser(authorPersonId, 1L, familyId, FamilyRole.PARENT));
        try {
            ScheduleRequest req = new ScheduleRequest(title, null, null, Instant.now(), null, null, null, false,
                    visibility, ScheduleType.EVENT, null, null, null, null);
            scheduleService.create(req);
        } finally {
            FamilyContext.clear();
        }
    }

    @Test
    void 오늘_일정이_있으면_1건을_보낸다() {
        Long familyId = familyRepository.saveAndFlush(new Family("데일리브리프가족1")).getId();
        Long personId = newPersonInFamily(familyId, "사람1");
        subscribe(familyId, personId, "brief-a");
        createTodaySchedule(familyId, personId, Visibility.PRIVATE, "점심 약속");
        when(sender.send(any(), any())).thenReturn(WebPushSender.Outcome.SUCCESS);

        dailyBriefJob.run();

        verify(sender, times(1)).send(any(), any());
        PersonSetting setting = settingRepository.findByPersonId(personId).orElseThrow();
        assertThat(setting.getDailyBriefSentOn()).isEqualTo(LocalDate.now(KST));
    }

    @Test
    void 일정이_없으면_보내지_않고_sent_on만_기록한다() {
        Long familyId = familyRepository.saveAndFlush(new Family("데일리브리프가족2")).getId();
        Long personId = newPersonInFamily(familyId, "사람2");
        subscribe(familyId, personId, "brief-b");

        dailyBriefJob.run();

        verify(sender, never()).send(any(), any());
        PersonSetting setting = settingRepository.findByPersonId(personId).orElseThrow();
        assertThat(setting.getDailyBriefSentOn()).isEqualTo(LocalDate.now(KST));
    }

    @Test
    void 같은_날_두_번_돌아도_1번만_보낸다() {
        Long familyId = familyRepository.saveAndFlush(new Family("데일리브리프가족3")).getId();
        Long personId = newPersonInFamily(familyId, "사람3");
        subscribe(familyId, personId, "brief-c");
        createTodaySchedule(familyId, personId, Visibility.PRIVATE, "점심 약속");
        when(sender.send(any(), any())).thenReturn(WebPushSender.Outcome.SUCCESS);

        dailyBriefJob.run();
        dailyBriefJob.run();

        verify(sender, times(1)).send(any(), any());
    }

    @Test
    void 설정이_꺼져_있으면_보내지_않는다() {
        Long familyId = familyRepository.saveAndFlush(new Family("데일리브리프가족4")).getId();
        Long personId = newPersonInFamily(familyId, "사람4");
        subscribe(familyId, personId, "brief-d");
        createTodaySchedule(familyId, personId, Visibility.PRIVATE, "점심 약속");
        PersonSetting setting = new PersonSetting(personId, DetailLevel.FULL);
        setting.changeNotificationSettings(true, null, null, false); // notifyDailyBrief 끔
        settingRepository.saveAndFlush(setting);

        dailyBriefJob.run();

        verify(sender, never()).send(any(), any());
    }

    @Test
    void 구독이_없으면_대상이_아니다() {
        Long familyId = familyRepository.saveAndFlush(new Family("데일리브리프가족5")).getId();
        Long personId = newPersonInFamily(familyId, "사람5");
        createTodaySchedule(familyId, personId, Visibility.PRIVATE, "점심 약속");
        // 구독을 만들지 않는다.

        dailyBriefJob.run();

        verify(sender, never()).send(any(), any());
        assertThat(settingRepository.findByPersonId(personId)).isEmpty(); // 처리 자체가 안 됨(lazy 그대로).
    }

    @Test
    void 다른_사람의_PRIVATE_일정은_들어가지_않는다() {
        Long familyId = familyRepository.saveAndFlush(new Family("데일리브리프가족6")).getId();
        Long authorId = newPersonInFamily(familyId, "작성자");
        Long viewerId = newPersonInFamily(familyId, "열람자");
        subscribe(familyId, viewerId, "brief-f");
        createTodaySchedule(familyId, authorId, Visibility.PRIVATE, "작성자만 보는 일정");

        dailyBriefJob.run();

        verify(sender, never()).send(any(), any());
        PersonSetting viewerSetting = settingRepository.findByPersonId(viewerId).orElseThrow();
        assertThat(viewerSetting.getDailyBriefSentOn()).isEqualTo(LocalDate.now(KST)); // 처리는 됐다 — 보낼 게 없었을 뿐.
    }
}
