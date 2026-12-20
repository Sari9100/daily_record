package com.familyos.person.service;

import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.FamilyRole;
import com.familyos.common.error.BusinessException;
import com.familyos.person.dto.PersonSettingResponse;
import com.familyos.person.entity.DetailLevel;
import com.familyos.person.entity.FamilyMembership;
import com.familyos.person.entity.MemberColor;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.entity.StatsBasis;
import com.familyos.person.entity.ViewMode;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonSettingRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 개인 설정 — lazy 생성.
 *
 * <p>GET: 행이 없으면 기본값(FULL / 화면별 CALENDAR / shareLedgerWithParents=true / memberColor=null)
 * 응답(404 아님). PUT: 최초 호출 시 행 생성(upsert).
 */
@Service
@Transactional(readOnly = true)
public class PersonSettingService {

    private final PersonSettingRepository settingRepository;
    private final FamilyMembershipRepository membershipRepository;

    public PersonSettingService(PersonSettingRepository settingRepository,
                                FamilyMembershipRepository membershipRepository) {
        this.settingRepository = settingRepository;
        this.membershipRepository = membershipRepository;
    }

    public PersonSettingResponse getMySettings() {
        Long personId = FamilyContext.getPersonId();
        Optional<PersonSetting> existing = settingRepository.findByPersonId(personId);
        StatsBasis basis = resolvedBasisOf(existing.map(PersonSetting::getStatsDefaultBasis).orElse(null), personId);
        return existing
                .map(s -> toResponse(s, basis))
                .orElseGet(() -> new PersonSettingResponse(
                        DetailLevel.FULL, ViewMode.CALENDAR, ViewMode.CALENDAR, ViewMode.CALENDAR, true, null, basis,
                        true, null, true, true));
    }

    @Transactional
    public PersonSettingResponse updateMySettings(
            DetailLevel sharedScheduleDetailLevel,
            ViewMode ledgerDefaultView,
            ViewMode scheduleDefaultView,
            ViewMode diaryDefaultView,
            @Nullable Boolean shareLedgerWithParents,
            @Nullable StatsBasis statsDefaultBasis) {
        Long personId = FamilyContext.getPersonId();
        PersonSetting setting = settingRepository.findByPersonId(personId)
                .orElseGet(() -> new PersonSetting(personId, sharedScheduleDetailLevel));
        setting.changeSharedScheduleDetailLevel(sharedScheduleDetailLevel);
        setting.changeLedgerDefaultView(ledgerDefaultView);
        setting.changeScheduleDefaultView(scheduleDefaultView);
        setting.changeDiaryDefaultView(diaryDefaultView);
        if (shareLedgerWithParents != null) {
            setting.changeShareLedgerWithParents(shareLedgerWithParents);
        }
        if (statsDefaultBasis != null) {
            setting.changeStatsDefaultBasis(statsDefaultBasis);
        }
        settingRepository.save(setting); // upsert
        return toResponse(setting, resolvedBasisOf(setting.getStatsDefaultBasis(), personId));
    }

    /**
     * 통계 기본 기준(S4) — 저장값이 있으면 그 값, 없으면 역할 기본값(부모 ACCOUNT_OWNER, 자녀 ACTOR).
     * {@code TransactionStatisticsService}가 basis 가 없는 subject 에 대해 이 메서드를 쓴다.
     */
    public StatsBasis resolveStatsBasis(Long personId) {
        StatsBasis stored = settingRepository.findByPersonId(personId)
                .map(PersonSetting::getStatsDefaultBasis)
                .orElse(null);
        return resolvedBasisOf(stored, personId);
    }

    private StatsBasis resolvedBasisOf(@Nullable StatsBasis stored, Long personId) {
        if (stored != null) {
            return stored;
        }
        FamilyRole role = roleOf(personId);
        return role == FamilyRole.PARENT ? StatsBasis.ACCOUNT_OWNER : StatsBasis.ACTOR;
    }

    private FamilyRole roleOf(Long personId) {
        Long familyId = FamilyContext.getFamilyId();
        return membershipRepository.findByFamily_IdAndPerson_Id(familyId, personId)
                .map(FamilyMembership::getRole)
                .orElseThrow(() -> new IllegalStateException("가족 멤버십을 찾을 수 없습니다: personId=" + personId));
    }

    /**
     * 구성원 색 변경(S2). 같은 가족의 다른 구성원의 현재 실제 색(MemberColorResolver 결과)과 같으면 422.
     * null 은 기본 배정으로 되돌림(항상 허용).
     */
    @Transactional
    public PersonSettingResponse changeMemberColor(@Nullable MemberColor color) {
        Long personId = FamilyContext.getPersonId();
        if (color != null) {
            assertColorNotTakenByOthers(personId, color);
        }
        PersonSetting setting = settingRepository.findByPersonId(personId)
                .orElseGet(() -> new PersonSetting(personId, DetailLevel.FULL));
        setting.changeMemberColor(color);
        settingRepository.save(setting); // upsert
        return toResponse(setting, resolvedBasisOf(setting.getStatsDefaultBasis(), personId));
    }

    /**
     * problems/15 §3 B1: 나를 뺀 구성원만으로 resolve하면 "내가 없을 때의 색"과 비교하게 되어 결함이 생긴다
     * (나를 뺀 계산에서는 상대의 기본 색이 당겨져, 상대의 "현재 실제 색"을 내가 그대로 고를 수 있었음).
     * 가족 전체(나 포함, 내 현재 explicit 그대로)로 resolve한 뒤 **나를 제외한 값**에 요청 색이 있는지로 판정한다.
     */
    private void assertColorNotTakenByOthers(Long personId, MemberColor requested) {
        Long familyId = FamilyContext.getFamilyId();
        List<Long> allPersonIds = membershipRepository.findAliveByFamilyIdFetchPerson(familyId).stream()
                .map(m -> m.getPerson().getId())
                .toList();
        if (allPersonIds.size() <= 1) {
            return;
        }
        Map<Long, MemberColor> explicit = settingRepository.findByPersonIdIn(allPersonIds).stream()
                .filter(s -> s.getMemberColor() != null)
                .collect(Collectors.toMap(PersonSetting::getPersonId, PersonSetting::getMemberColor));
        Map<Long, MemberColor> resolved = MemberColorResolver.resolve(allPersonIds, explicit);
        boolean takenByOther = resolved.entrySet().stream()
                .anyMatch(e -> !e.getKey().equals(personId) && e.getValue() == requested);
        if (takenByOther) {
            throw BusinessException.withReason(PersonRejectReason.MEMBER_COLOR_TAKEN,
                    "이미 다른 가족 구성원이 사용 중인 색이에요.");
        }
    }

    private PersonSettingResponse toResponse(PersonSetting setting, StatsBasis resolvedBasis) {
        return new PersonSettingResponse(
                setting.getSharedScheduleDetailLevel(),
                setting.getLedgerDefaultView(),
                setting.getScheduleDefaultView(),
                setting.getDiaryDefaultView(),
                setting.isShareLedgerWithParents(),
                setting.getMemberColor(),
                resolvedBasis,
                setting.isNotifySharedSpend(),
                setting.getNotifyMinAmount(),
                setting.isNotifyComments(),
                setting.isNotifyDailyBrief());
    }

    /** [S5 N13, N-4a P17] PUT /api/v1/me/settings/notifications — 전체 교체(null = 하한 없음). */
    @Transactional
    public PersonSettingResponse updateNotificationSettings(boolean notifySharedSpend, @Nullable Long notifyMinAmount,
                                                             @Nullable Boolean notifyComments,
                                                             @Nullable Boolean notifyDailyBrief) {
        Long personId = FamilyContext.getPersonId();
        PersonSetting setting = settingRepository.findByPersonId(personId)
                .orElseGet(() -> new PersonSetting(personId, DetailLevel.FULL));
        setting.changeNotificationSettings(notifySharedSpend, notifyMinAmount, notifyComments, notifyDailyBrief);
        settingRepository.save(setting); // upsert
        return toResponse(setting, resolvedBasisOf(setting.getStatsDefaultBasis(), personId));
    }
}
