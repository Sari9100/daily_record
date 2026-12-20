package com.familyos.push;

import com.familyos.common.domain.FamilyRole;
import com.familyos.notification.entity.Notification;
import com.familyos.notification.entity.NotificationType;
import com.familyos.notification.repository.NotificationRepository;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.push.entity.PushKind;
import com.familyos.push.entity.PushSubscription;
import com.familyos.push.repository.PushSubscriptionRepository;
import com.familyos.push.service.PushDispatcher;
import com.familyos.push.service.WebPushSender;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * architecture/45 §4 — PushDispatcher 통합: 실제 HTTP 전송({@link WebPushSender})은
 * {@code @MockitoBean}으로 바꿔치기해 P6·P8 로직만 검증한다.
 */
@SpringBootTest(properties = {
        "familyos.push.vapid.public-key=BLMZOutZMcAvWM9kDAIZiBzvgZhIEf05JK9DVE4jVO6HKP-BFTl",
        "familyos.push.vapid.private-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        "familyos.push.vapid.subject=mailto:test@example.com"
})
class PushDispatcherIntegrationTest extends AbstractIntegrationTest {

    @MockitoBean
    WebPushSender sender;

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired NotificationRepository notificationRepository;
    @Autowired PushSubscriptionRepository subscriptionRepository;
    @Autowired PushDispatcher dispatcher;

    private Long subscribe(Long familyId, Long personId, String endpointSuffix) {
        return subscriptionRepository.saveAndFlush(new PushSubscription(familyId, personId, PushKind.WEB,
                "https://push.example.net/send/" + endpointSuffix, "hash-" + endpointSuffix,
                "p256dh-" + endpointSuffix, "auth-" + endpointSuffix, "ua")).getId();
    }

    private Long notify(Long familyId, Long personId, Instant visibleAfter) {
        return notificationRepository.saveAndFlush(new Notification(familyId, personId,
                NotificationType.SHARED_ACCOUNT_SPEND, 1L, 2L, "{\"message\":\"테스트\"}", null, visibleAfter)).getId();
    }

    @Test
    void visible_알림은_1회만_발송되고_pushed_at이_채워진다() {
        Long familyId = familyRepository.saveAndFlush(new Family("디스패처가족1")).getId();
        Long personId = newFamilyPerson(familyId, "사람1");
        subscribe(familyId, personId, "disp-a");
        Long notificationId = notify(familyId, personId, Instant.now().minusSeconds(1));
        when(sender.send(any(), any())).thenReturn(WebPushSender.Outcome.SUCCESS);

        dispatcher.dispatch();

        Notification n = notificationRepository.findById(notificationId).orElseThrow();
        assertThat(n.getPushedAt()).isNotNull();
        verify(sender, org.mockito.Mockito.times(1)).send(any(), any());

        dispatcher.dispatch(); // 두 번째 호출 — 다시 보내지 않는다(최대 1회).
        verify(sender, org.mockito.Mockito.times(1)).send(any(), any());
    }

    @Test
    void visible_after가_미래인_알림은_보내지_않는다() {
        Long familyId = familyRepository.saveAndFlush(new Family("디스패처가족2")).getId();
        Long personId = newFamilyPerson(familyId, "사람2");
        subscribe(familyId, personId, "disp-b");
        Long notificationId = notify(familyId, personId, Instant.now().plusSeconds(3600));

        dispatcher.dispatch();

        Notification n = notificationRepository.findById(notificationId).orElseThrow();
        assertThat(n.getPushedAt()).isNull();
        verify(sender, never()).send(any(), any());
    }

    @Test
    void 삭제된_알림은_보내지_않는다() {
        Long familyId = familyRepository.saveAndFlush(new Family("디스패처가족3")).getId();
        Long personId = newFamilyPerson(familyId, "사람3");
        subscribe(familyId, personId, "disp-c");
        Notification n = new Notification(familyId, personId, NotificationType.SHARED_ACCOUNT_SPEND, 1L, 2L,
                "{\"message\":\"테스트\"}", null, Instant.now().minusSeconds(1));
        n.cancel(Instant.now());
        notificationRepository.saveAndFlush(n);

        dispatcher.dispatch();

        verify(sender, never()).send(any(), any());
    }

    @Test
    void 응답이_410이면_구독이_삭제된다() {
        Long familyId = familyRepository.saveAndFlush(new Family("디스패처가족4")).getId();
        Long personId = newFamilyPerson(familyId, "사람4");
        Long subId = subscribe(familyId, personId, "disp-d");
        notify(familyId, personId, Instant.now().minusSeconds(1));
        when(sender.send(any(), any())).thenReturn(WebPushSender.Outcome.GONE);

        dispatcher.dispatch();

        assertThat(subscriptionRepository.findById(subId)).isEmpty();
    }

    @Test
    void 실패하면_failure_count가_늘어난다() {
        Long familyId = familyRepository.saveAndFlush(new Family("디스패처가족5")).getId();
        Long personId = newFamilyPerson(familyId, "사람5");
        Long subId = subscribe(familyId, personId, "disp-e");
        notify(familyId, personId, Instant.now().minusSeconds(1));
        when(sender.send(any(), any())).thenReturn(WebPushSender.Outcome.FAILURE);

        dispatcher.dispatch();

        PushSubscription sub = subscriptionRepository.findById(subId).orElseThrow();
        assertThat(sub.getFailureCount()).isEqualTo(1);
    }

    @Test
    void 다른_가족의_구독으로는_가지_않는다() {
        Long familyAId = familyRepository.saveAndFlush(new Family("디스패처가족A")).getId();
        Long personA = newFamilyPerson(familyAId, "사람A");
        Long familyBId = familyRepository.saveAndFlush(new Family("디스패처가족B")).getId();
        Long personB = newFamilyPerson(familyBId, "사람B");
        subscribe(familyAId, personA, "disp-f-a");
        subscribe(familyBId, personB, "disp-f-b");
        notify(familyAId, personA, Instant.now().minusSeconds(1));
        when(sender.send(any(), any())).thenReturn(WebPushSender.Outcome.SUCCESS);

        dispatcher.dispatch();

        verify(sender, org.mockito.Mockito.times(1)).send(
                argThat(s -> s.getPersonId().equals(personA)), any());
        verify(sender, never()).send(argThat(s -> s.getPersonId().equals(personB)), any());
    }

    private Long newFamilyPerson(Long familyId, String personName) {
        Long personId = personRepository.saveAndFlush(new Person(personName, null, null)).getId();
        Family family = familyRepository.findById(familyId).orElseThrow();
        Person person = personRepository.findById(personId).orElseThrow();
        membershipRepository.saveAndFlush(new FamilyMembership(family, person, FamilyRole.PARENT, Instant.now()));
        return personId;
    }
}
