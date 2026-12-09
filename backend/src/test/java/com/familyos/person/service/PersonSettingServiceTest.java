package com.familyos.person.service;

import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.BusinessException;
import com.familyos.person.dto.PersonSettingResponse;
import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.Family;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.MemberColor;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.entity.StatsBasis;
import com.familyos.person.entity.ViewMode;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonSettingRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PersonSettingService lazy-upsert 검증: 행 없을 때 기본값 응답, PUT으로 upsert,
 * S2(architecture/17) shareLedgerWithParents null=유지·구성원 색 충돌 검증.
 */
@ExtendWith(MockitoExtension.class)
class PersonSettingServiceTest {

    private static final Long PERSON_ID = 10L;
    private static final Long FAMILY_ID = 1L;
    private static final Long OTHER_PERSON_ID = 20L;

    @Mock PersonSettingRepository settingRepository;
    @Mock FamilyMembershipRepository membershipRepository;

    PersonSettingService service;

    @BeforeEach
    void setUp() {
        service = new PersonSettingService(settingRepository, membershipRepository);
        FamilyContext.set(new AuthUser(PERSON_ID, 1L, FAMILY_ID, FamilyRole.PARENT));
    }

    @AfterEach
    void tearDown() {
        FamilyContext.clear();
    }

    private static Person person(Long id) {
        Person p = new Person("사람" + id, null, null);
        ReflectionTestUtils.setField(p, "id", id);
        return p;
    }

    private static FamilyMembership membership(Family family, Long personId, FamilyRole role) {
        return new FamilyMembership(family, person(personId), role, Instant.now());
    }

    /** resolveStatsBasis(S4)가 저장값 없을 때 쓰는 역할 조회 — 이 메서드를 거치는 테스트만 stub한다. */
    private void stubRole(FamilyRole role) {
        when(membershipRepository.findByFamily_IdAndPerson_Id(FAMILY_ID, PERSON_ID))
                .thenReturn(Optional.of(membership(new Family("가족"), PERSON_ID, role)));
    }

    @Test
    void getMySettings_returnsDefaults_whenNoRowExists() {
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.empty());
        stubRole(FamilyRole.PARENT);

        PersonSettingResponse response = service.getMySettings();

        assertThat(response.sharedScheduleDetailLevel()).isEqualTo(DetailLevel.FULL);
        assertThat(response.ledgerDefaultView()).isEqualTo(ViewMode.CALENDAR);
        assertThat(response.scheduleDefaultView()).isEqualTo(ViewMode.CALENDAR);
        assertThat(response.diaryDefaultView()).isEqualTo(ViewMode.CALENDAR);
        assertThat(response.shareLedgerWithParents()).isTrue(); // 행 없음 = 기본 공개(R3)
        assertThat(response.memberColor()).isNull();
        assertThat(response.statsDefaultBasis()).isEqualTo(StatsBasis.ACCOUNT_OWNER); // 행 없음 = 역할 기본값(부모)
    }

    @Test
    void getMySettings_자녀_역할기본값은_ACTOR다() {
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.empty());
        stubRole(FamilyRole.CHILD);

        PersonSettingResponse response = service.getMySettings();

        assertThat(response.statsDefaultBasis()).isEqualTo(StatsBasis.ACTOR);
    }

    @Test
    void updateMySettings_upsertsAllFourFields() {
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.empty());
        when(settingRepository.save(any(PersonSetting.class))).thenAnswer(inv -> inv.getArgument(0));
        stubRole(FamilyRole.PARENT);

        PersonSettingResponse response = service.updateMySettings(
                DetailLevel.SUMMARY, ViewMode.CALENDAR, ViewMode.CALENDAR, ViewMode.INLINE, null, null);

        assertThat(response.sharedScheduleDetailLevel()).isEqualTo(DetailLevel.SUMMARY);
        assertThat(response.ledgerDefaultView()).isEqualTo(ViewMode.CALENDAR);
        assertThat(response.scheduleDefaultView()).isEqualTo(ViewMode.CALENDAR);
        assertThat(response.diaryDefaultView()).isEqualTo(ViewMode.INLINE);
        verify(settingRepository).save(any(PersonSetting.class));
    }

    @Test
    void updateMySettings_shareLedgerWithParents가_null이면_기존값을_유지한다() {
        PersonSetting existing = new PersonSetting(PERSON_ID, DetailLevel.FULL);
        existing.changeShareLedgerWithParents(false);
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.of(existing));
        when(settingRepository.save(any(PersonSetting.class))).thenAnswer(inv -> inv.getArgument(0));
        stubRole(FamilyRole.PARENT);

        PersonSettingResponse response = service.updateMySettings(
                DetailLevel.FULL, ViewMode.CALENDAR, ViewMode.CALENDAR, ViewMode.CALENDAR, null, null);

        assertThat(response.shareLedgerWithParents()).isFalse(); // null = 유지
    }

    @Test
    void updateMySettings_shareLedgerWithParents를_명시하면_반영된다() {
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.empty());
        when(settingRepository.save(any(PersonSetting.class))).thenAnswer(inv -> inv.getArgument(0));
        stubRole(FamilyRole.PARENT);

        PersonSettingResponse response = service.updateMySettings(
                DetailLevel.FULL, ViewMode.CALENDAR, ViewMode.CALENDAR, ViewMode.CALENDAR, false, null);

        assertThat(response.shareLedgerWithParents()).isFalse();
    }

    // ---- 통계 기본 기준(S4) ----

    @Test
    void updateMySettings_statsDefaultBasis가_null이면_기존값을_유지한다() {
        PersonSetting existing = new PersonSetting(PERSON_ID, DetailLevel.FULL);
        existing.changeStatsDefaultBasis(StatsBasis.ACTOR);
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.of(existing));
        when(settingRepository.save(any(PersonSetting.class))).thenAnswer(inv -> inv.getArgument(0));

        PersonSettingResponse response = service.updateMySettings(
                DetailLevel.FULL, ViewMode.CALENDAR, ViewMode.CALENDAR, ViewMode.CALENDAR, null, null);

        assertThat(response.statsDefaultBasis()).isEqualTo(StatsBasis.ACTOR); // null = 유지, 역할 조회 불필요
    }

    @Test
    void updateMySettings_statsDefaultBasis를_명시하면_저장값이_응답된다() {
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.empty());
        when(settingRepository.save(any(PersonSetting.class))).thenAnswer(inv -> inv.getArgument(0));

        PersonSettingResponse response = service.updateMySettings(
                DetailLevel.FULL, ViewMode.CALENDAR, ViewMode.CALENDAR, ViewMode.CALENDAR, null, StatsBasis.ACTOR);

        assertThat(response.statsDefaultBasis()).isEqualTo(StatsBasis.ACTOR); // 저장값 있음 = 역할 조회 불필요
    }

    @Test
    void resolveStatsBasis_저장값_있으면_역할과_무관하게_그_값이다() {
        PersonSetting existing = new PersonSetting(PERSON_ID, DetailLevel.FULL);
        existing.changeStatsDefaultBasis(StatsBasis.ACTOR);
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.of(existing));

        assertThat(service.resolveStatsBasis(PERSON_ID)).isEqualTo(StatsBasis.ACTOR);
    }

    @Test
    void resolveStatsBasis_저장값_없으면_역할기본값이다() {
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.empty());
        stubRole(FamilyRole.PARENT);

        assertThat(service.resolveStatsBasis(PERSON_ID)).isEqualTo(StatsBasis.ACCOUNT_OWNER);
    }

    // ---- 구성원 색(S2) ----

    @Test
    void changeMemberColor_다른_구성원이_안쓰는_색은_허용된다() {
        Family family = new Family("가족");
        when(membershipRepository.findAliveByFamilyIdFetchPerson(FAMILY_ID)).thenReturn(List.of(
                membership(family, PERSON_ID, FamilyRole.PARENT),
                membership(family, OTHER_PERSON_ID, FamilyRole.PARENT)));
        when(settingRepository.findByPersonIdIn(List.of(PERSON_ID, OTHER_PERSON_ID))).thenReturn(List.of());
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.empty());
        when(settingRepository.save(any(PersonSetting.class))).thenAnswer(inv -> inv.getArgument(0));
        stubRole(FamilyRole.PARENT);

        PersonSettingResponse response = service.changeMemberColor(MemberColor.TEAL);

        assertThat(response.memberColor()).isEqualTo(MemberColor.TEAL);
    }

    @Test
    void changeMemberColor_다른_구성원의_실제_색과_같으면_422() {
        Family family = new Family("가족");
        when(membershipRepository.findAliveByFamilyIdFetchPerson(FAMILY_ID)).thenReturn(List.of(
                membership(family, PERSON_ID, FamilyRole.PARENT),
                membership(family, OTHER_PERSON_ID, FamilyRole.PARENT)));
        PersonSetting otherSetting = new PersonSetting(OTHER_PERSON_ID, DetailLevel.FULL);
        otherSetting.changeMemberColor(MemberColor.VIOLET);
        when(settingRepository.findByPersonIdIn(List.of(PERSON_ID, OTHER_PERSON_ID))).thenReturn(List.of(otherSetting));

        assertThatThrownBy(() -> service.changeMemberColor(MemberColor.VIOLET))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(PersonRejectReason.MEMBER_COLOR_TAKEN);
    }

    @Test
    void changeMemberColor_null이면_항상_허용된다_기본배정으로_복귀() {
        when(settingRepository.findByPersonId(PERSON_ID)).thenReturn(Optional.empty());
        when(settingRepository.save(any(PersonSetting.class))).thenAnswer(inv -> inv.getArgument(0));
        stubRole(FamilyRole.PARENT);

        PersonSettingResponse response = service.changeMemberColor(null);

        assertThat(response.memberColor()).isNull();
    }

    /**
     * problems/15 §3 B1 회귀 테스트: "나를 뺀" 구성원만으로 resolve하면 이 케이스가 (버그 상) 통과해버린다 —
     * 나를 뺀 계산에서는 20L 혼자라 위치0=ORANGE가 되어 AMBER와 안 겹친다고 오판한다.
     * 가족 전체(10L, 20L)로 resolve하면 20L 의 실제 위치 기본색은 AMBER(위치1) → 10L 이 AMBER 를 고르면 422여야 한다.
     */
    @Test
    void changeMemberColor_다른_구성원이_명시하지_않은_기본_색과_같아도_422() {
        Family family = new Family("가족"); // PERSON_ID(10L) < OTHER_PERSON_ID(20L)
        when(membershipRepository.findAliveByFamilyIdFetchPerson(FAMILY_ID)).thenReturn(List.of(
                membership(family, PERSON_ID, FamilyRole.PARENT),
                membership(family, OTHER_PERSON_ID, FamilyRole.PARENT)));
        when(settingRepository.findByPersonIdIn(List.of(PERSON_ID, OTHER_PERSON_ID))).thenReturn(List.of());

        // OTHER_PERSON_ID(20L) 의 위치 기본색 = AMBER(정렬순서 두번째). PERSON_ID(10L) 가 그 색을 요청.
        assertThatThrownBy(() -> service.changeMemberColor(MemberColor.AMBER))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getReason())
                .isEqualTo(PersonRejectReason.MEMBER_COLOR_TAKEN);
    }
}
