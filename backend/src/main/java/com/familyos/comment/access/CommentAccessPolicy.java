package com.familyos.comment.access;

import com.familyos.comment.entity.CommentTargetType;
import com.familyos.common.entity.VisibleResource;
import com.familyos.common.security.VisibilityGuard;
import com.familyos.diary.entity.Diary;
import com.familyos.diary.entity.DiarySubject;
import com.familyos.diary.repository.DiaryRepository;
import com.familyos.diary.repository.DiarySubjectRepository;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.ledger.dto.TransactionRow;
import com.familyos.ledger.mapper.TransactionQueryMapper;
import com.familyos.schedule.entity.Schedule;
import com.familyos.schedule.entity.ScheduleSubject;
import com.familyos.schedule.repository.ScheduleRepository;
import com.familyos.schedule.repository.ScheduleSubjectRepository;
import com.familyos.collection.repository.CollectionRepository;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * 코멘트 권한 — 코멘트 자체에는 visibility 가 없다. 대상 종류별 기존 정책에 위임한다(architecture/39 K1).
 *
 * <ul>
 *   <li>TRANSACTION: {@code TransactionQueryMapper.findVisibleRow} 가 non-null 이고 마스킹이 아닐 때</li>
 *   <li>SCHEDULE·DIARY: {@link VisibilityGuard#canView}(새 public 판정, K2) — 기존 단건 조회와 같은 규칙</li>
 *   <li>EVENT: 같은 가족이면 된다(존재 = family 격리 조회 성공)</li>
 * </ul>
 *
 * <p>지금 사용자뿐 아니라 다른 사람(멘션 대상·알림 수신자) 기준 판정도 전부 이 메서드 하나를 쓴다 —
 * {@link LedgerAccessPolicy#viewerFor}(familyId, personId)로 임의 personId 의 ViewerContext/역할을
 * 구한다(FamilyContext 밖인 알림 리스너에서도 쓸 수 있다, S5 선례와 같은 방식).
 */
@Component
public class CommentAccessPolicy {

    private final LedgerAccessPolicy ledgerPolicy;
    private final TransactionQueryMapper transactionQueryMapper;
    private final VisibilityGuard visibilityGuard;
    private final ScheduleRepository scheduleRepository;
    private final ScheduleSubjectRepository scheduleSubjectRepository;
    private final DiaryRepository diaryRepository;
    private final DiarySubjectRepository diarySubjectRepository;
    private final CollectionRepository collectionRepository;

    public CommentAccessPolicy(LedgerAccessPolicy ledgerPolicy,
                               TransactionQueryMapper transactionQueryMapper,
                               VisibilityGuard visibilityGuard,
                               ScheduleRepository scheduleRepository,
                               ScheduleSubjectRepository scheduleSubjectRepository,
                               DiaryRepository diaryRepository,
                               DiarySubjectRepository diarySubjectRepository,
                               CollectionRepository collectionRepository) {
        this.ledgerPolicy = ledgerPolicy;
        this.transactionQueryMapper = transactionQueryMapper;
        this.visibilityGuard = visibilityGuard;
        this.scheduleRepository = scheduleRepository;
        this.scheduleSubjectRepository = scheduleSubjectRepository;
        this.diaryRepository = diaryRepository;
        this.diarySubjectRepository = diarySubjectRepository;
        this.collectionRepository = collectionRepository;
    }

    /** 대상을 볼 수 있는가(쓰기·읽기·멘션·알림 수신 — 전부 이 하나로 판정). */
    public boolean canSee(CommentTargetType targetType, Long targetId, Long familyId, Long personId) {
        return switch (targetType) {
            case TRANSACTION -> canSeeTransaction(targetId, familyId, personId);
            case SCHEDULE -> canSeeSchedule(targetId, familyId, personId);
            case DIARY -> canSeeDiary(targetId, familyId, personId);
            case EVENT -> canSeeEvent(targetId, familyId);
        };
    }

    private boolean canSeeTransaction(Long targetId, Long familyId, Long personId) {
        ViewerContext v = ledgerPolicy.viewerFor(familyId, personId);
        TransactionRow row = transactionQueryMapper.findVisibleRow(v.familyId(), v.personId(), v.isParent(),
                v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(), targetId);
        return row != null && !row.masked();
    }

    private boolean canSeeSchedule(Long targetId, Long familyId, Long personId) {
        Schedule schedule = scheduleRepository.findByIdAndFamilyId(targetId, familyId).orElse(null);
        if (schedule == null) {
            return false;
        }
        Set<Long> subjects = scheduleSubjectRepository.findByScheduleIdAndFamilyId(targetId, familyId).stream()
                .map(ScheduleSubject::getPersonId).collect(Collectors.toSet());
        boolean isParent = ledgerPolicy.viewerFor(familyId, personId).isParent();
        return visibilityGuard.canView(
                new VisibleResource(schedule.getVisibility(), schedule.getCreatedBy(), subjects), personId, isParent);
    }

    private boolean canSeeDiary(Long targetId, Long familyId, Long personId) {
        Diary diary = diaryRepository.findByIdAndFamilyId(targetId, familyId).orElse(null);
        if (diary == null) {
            return false;
        }
        Set<Long> subjects = diarySubjectRepository.findByDiaryIdAndFamilyId(targetId, familyId).stream()
                .map(DiarySubject::getPersonId).collect(Collectors.toSet());
        boolean isParent = ledgerPolicy.viewerFor(familyId, personId).isParent();
        return visibilityGuard.canView(
                new VisibleResource(diary.getVisibility(), diary.getCreatedBy(), subjects), personId, isParent);
    }

    /** EVENT(이벤트)는 같은 가족 전원이 본다 — family 격리 조회 성공 여부만. */
    private boolean canSeeEvent(Long targetId, Long familyId) {
        return collectionRepository.findByIdAndFamilyId(targetId, familyId).isPresent();
    }
}
