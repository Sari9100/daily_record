package com.familyos.push;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.BusinessException;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.FamilyRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.person.repository.PersonSettingRepository;
import com.familyos.person.service.PersonSettingService;
import com.familyos.push.dto.SubscribeRequest;
import com.familyos.push.dto.UnsubscribeRequest;
import com.familyos.push.repository.PushSubscriptionRepository;
import com.familyos.push.service.PushSubscriptionService;
import com.familyos.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** architecture/45 §4 — 구독 API(서비스 계층 직접 호출, 이 레포 기존 통합테스트 관례와 같은 방식). */
@SpringBootTest
class PushSubscriptionServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired FamilyRepository familyRepository;
    @Autowired PersonRepository personRepository;
    @Autowired FamilyMembershipRepository membershipRepository;
    @Autowired PersonSettingRepository settingRepository;
    @Autowired PushSubscriptionRepository subscriptionRepository;
    @Autowired PushSubscriptionService subscriptionService;
    @Autowired PersonSettingService personSettingService;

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

    @Test
    void 같은_endpoint로_다시_등록하면_사람이_바뀐다() {
        Long familyA = familyRepository.saveAndFlush(new Family("구독API가족A")).getId();
        Long personA = newPersonInFamily(familyA, "사람A");
        Long familyB = familyRepository.saveAndFlush(new Family("구독API가족B")).getId();
        Long personB = newPersonInFamily(familyB, "사람B");
        String endpoint = "https://push.example.net/send/shared-device";

        FamilyContext.set(new AuthUser(personA, 1L, familyA, FamilyRole.PARENT));
        subscriptionService.subscribe(new SubscribeRequest("WEB", endpoint,
                new SubscribeRequest.Keys("p256dh-1", "auth-1"), "ua"));
        FamilyContext.clear();

        FamilyContext.set(new AuthUser(personB, 1L, familyB, FamilyRole.PARENT));
        subscriptionService.subscribe(new SubscribeRequest("WEB", endpoint,
                new SubscribeRequest.Keys("p256dh-2", "auth-2"), "ua"));
        FamilyContext.clear();

        assertThat(subscriptionRepository.findByFamilyIdAndPersonId(familyA, personA)).isEmpty();
        var subsForB = subscriptionRepository.findByFamilyIdAndPersonId(familyB, personB);
        assertThat(subsForB).hasSize(1);
        assertThat(subsForB.get(0).getEndpoint()).isEqualTo(endpoint);
    }

    @Test
    void DELETE는_없는_엔드포인트에도_멱등하게_성공한다() {
        Long familyId = familyRepository.saveAndFlush(new Family("구독API가족C")).getId();
        Long personId = newPersonInFamily(familyId, "사람C");
        FamilyContext.set(new AuthUser(personId, 1L, familyId, FamilyRole.PARENT));

        subscriptionService.unsubscribe(new UnsubscribeRequest("https://push.example.net/send/never-existed"));
        // 예외 없이 끝나면 통과(멱등) — 추가로 실제 있는 것도 지워지는지 확인.
        subscriptionService.subscribe(new SubscribeRequest("WEB", "https://push.example.net/send/to-delete",
                new SubscribeRequest.Keys("p256dh", "auth"), "ua"));
        assertThat(subscriptionRepository.findByFamilyIdAndPersonId(familyId, personId)).hasSize(1);

        subscriptionService.unsubscribe(new UnsubscribeRequest("https://push.example.net/send/to-delete"));
        assertThat(subscriptionRepository.findByFamilyIdAndPersonId(familyId, personId)).isEmpty();
    }

    @Test
    void kind가_EXPO면_400이다() {
        Long familyId = familyRepository.saveAndFlush(new Family("구독API가족D")).getId();
        Long personId = newPersonInFamily(familyId, "사람D");
        FamilyContext.set(new AuthUser(personId, 1L, familyId, FamilyRole.PARENT));

        assertThatThrownBy(() -> subscriptionService.subscribe(
                new SubscribeRequest("EXPO", "ExponentPushToken[xxx]", null, null)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().name()).isEqualTo("VALIDATION_ERROR"));
    }

    @Test
    void notifyDailyBrief가_null이면_기존_값을_유지한다() {
        Long familyId = familyRepository.saveAndFlush(new Family("구독API가족E")).getId();
        Long personId = newPersonInFamily(familyId, "사람E");
        FamilyContext.set(new AuthUser(personId, 1L, familyId, FamilyRole.PARENT));

        personSettingService.updateNotificationSettings(true, null, null, false); // 끔
        var afterOff = personSettingService.updateNotificationSettings(true, 5_000L, null, null); // 건드리지 않음(null)

        assertThat(afterOff.notifyDailyBrief()).isFalse(); // 꺼진 채 유지돼야 한다.
        PersonSetting setting = settingRepository.findByPersonId(personId).orElseThrow();
        assertThat(setting.isNotifyDailyBrief()).isFalse();
    }
}
