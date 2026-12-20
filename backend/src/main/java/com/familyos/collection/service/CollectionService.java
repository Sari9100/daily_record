package com.familyos.collection.service;

import com.familyos.collection.dto.CollectionCoverRow;
import com.familyos.collection.dto.CollectionExpenseRow;
import com.familyos.collection.dto.CollectionPhotoCountRow;
import com.familyos.collection.dto.CollectionRequest;
import com.familyos.collection.dto.CollectionResponse;
import com.familyos.collection.dto.CollectionStatus;
import com.familyos.collection.dto.CollectionSummaryResponse;
import com.familyos.collection.entity.Collection;
import com.familyos.collection.entity.CollectionGuest;
import com.familyos.collection.entity.CollectionMember;
import com.familyos.collection.mapper.CollectionSummaryMapper;
import com.familyos.collection.repository.CollectionGuestRepository;
import com.familyos.collection.repository.CollectionMemberRepository;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.comment.dto.CommentCountRow;
import com.familyos.comment.entity.CommentTargetType;
import com.familyos.comment.repository.CommentRepository;
import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.entity.VisibleResource;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import com.familyos.common.error.NotFoundException;
import com.familyos.common.security.VisibilityGuard;
import com.familyos.diary.entity.Diary;
import com.familyos.diary.entity.DiarySubject;
import com.familyos.diary.repository.DiaryRepository;
import com.familyos.diary.repository.DiarySubjectRepository;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.photo.entity.Photo;
import com.familyos.photo.repository.PhotoRepository;
import com.familyos.storage.UrlSigner;
import com.familyos.tag.entity.CollectionTag;
import com.familyos.tag.entity.Tag;
import com.familyos.tag.repository.CollectionTagRepository;
import com.familyos.tag.repository.TagRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 이벤트(묶음) 관리. 가족 전체 공유(visibility 없음) — 같은 가족 구성원이 관리.
 * 단건은 family_id 명시 조회로 격리. 삭제는 soft-delete. 태그는 검색/분류 목적(1-4 alive 검증).
 *
 * <p>[R-b, architecture/30] 가족 참여자(member)·게스트(guest), 상태(status, V4), 목록 필터·정렬,
 * 집계(visibleExpense·photoCount, V5)를 추가한다.
 */
@Service
@Transactional(readOnly = true)
public class CollectionService {

    private static final String DEFAULT_ZONE = "Asia/Seoul";

    private final CollectionRepository collectionRepository;
    private final CollectionSummaryMapper summaryMapper;
    private final CollectionTagRepository collectionTagRepository;
    private final TagRepository tagRepository;
    private final CollectionMemberRepository memberRepository;
    private final CollectionGuestRepository guestRepository;
    private final FamilyMembershipRepository membershipRepository;
    private final PersonRepository personRepository;
    private final SoftDeleteSupport softDeleteSupport;
    private final LedgerAccessPolicy policy;
    private final CommentRepository commentRepository;
    private final PhotoRepository photoRepository;
    private final DiaryRepository diaryRepository;
    private final DiarySubjectRepository diarySubjectRepository;
    private final VisibilityGuard visibilityGuard;
    private final UrlSigner urlSigner;

    public CollectionService(CollectionRepository collectionRepository,
                             CollectionSummaryMapper summaryMapper,
                             CollectionTagRepository collectionTagRepository,
                             TagRepository tagRepository,
                             CollectionMemberRepository memberRepository,
                             CollectionGuestRepository guestRepository,
                             FamilyMembershipRepository membershipRepository,
                             PersonRepository personRepository,
                             SoftDeleteSupport softDeleteSupport,
                             LedgerAccessPolicy policy,
                             CommentRepository commentRepository,
                             PhotoRepository photoRepository,
                             DiaryRepository diaryRepository,
                             DiarySubjectRepository diarySubjectRepository,
                             VisibilityGuard visibilityGuard,
                             UrlSigner urlSigner) {
        this.collectionRepository = collectionRepository;
        this.summaryMapper = summaryMapper;
        this.collectionTagRepository = collectionTagRepository;
        this.tagRepository = tagRepository;
        this.memberRepository = memberRepository;
        this.guestRepository = guestRepository;
        this.membershipRepository = membershipRepository;
        this.personRepository = personRepository;
        this.softDeleteSupport = softDeleteSupport;
        this.policy = policy;
        this.commentRepository = commentRepository;
        this.photoRepository = photoRepository;
        this.diaryRepository = diaryRepository;
        this.diarySubjectRepository = diarySubjectRepository;
        this.visibilityGuard = visibilityGuard;
        this.urlSigner = urlSigner;
    }

    /**
     * 목록(§2.2). 필터는 모두 선택: status/year(시작일 연도, 뷰어 timezone)/tagId/memberId.
     * 정렬: ONGOING → UPCOMING(시작 오름차순) → PAST(시작 내림차순) → UNDATED(id 내림차순).
     */
    public List<CollectionResponse> list(@Nullable String status, @Nullable Integer year,
                                         @Nullable Long tagId, @Nullable Long memberId) {
        ViewerContext v = policy.viewer();
        Long familyId = v.familyId();
        CollectionStatus statusFilter = parseStatus(status);

        List<Collection> all = collectionRepository.findByFamilyIdOrderByIdDesc(familyId);
        if (all.isEmpty()) {
            return List.of();
        }
        List<Long> allIds = all.stream().map(Collection::getId).toList();

        Map<Long, List<String>> tagsByCollection = loadTagNames(familyId, allIds);
        Map<Long, Set<Long>> tagIdsByCollection = loadTagIds(familyId, allIds);
        Map<Long, Set<Long>> membersByCollection = loadMemberIdSets(familyId, allIds);
        Map<Long, List<String>> guestsByCollection = loadGuestNameLists(familyId, allIds);

        ZoneId zone = resolveZone(v.personId());
        Instant now = Instant.now();

        List<Scored> scored = all.stream()
                .filter(c -> tagId == null || tagIdsByCollection.getOrDefault(c.getId(), Set.of()).contains(tagId))
                .filter(c -> memberId == null || membersByCollection.getOrDefault(c.getId(), Set.of()).contains(memberId))
                .filter(c -> year == null || matchesYear(c, zone, year))
                .map(c -> new Scored(c, computeStatus(c, zone, now)))
                .filter(s -> statusFilter == null || s.status() == statusFilter)
                .sorted(Comparator.comparingInt((Scored s) -> statusRank(s.status()))
                        .thenComparing(s -> s, (a, b) -> compareWithinGroup(a.collection(), b.collection(), a.status())))
                .toList();

        List<Long> finalIds = scored.stream().map(s -> s.collection().getId()).toList();
        Map<Long, BigDecimal> expenseByCollection = loadExpenseByCollection(v, finalIds);
        Map<Long, Integer> photoCountByCollection = loadPhotoCountByCollection(v, finalIds);
        Map<Long, Integer> commentCountByCollection = loadCommentCounts(v.familyId(), finalIds);
        Map<Long, String> coverUrlByCollection = loadCoverUrlByCollection(v, finalIds);

        return scored.stream()
                .map(s -> CollectionResponse.from(s.collection(),
                        tagsByCollection.getOrDefault(s.collection().getId(), List.of()),
                        s.status(),
                        List.copyOf(membersByCollection.getOrDefault(s.collection().getId(), Set.of())),
                        guestsByCollection.getOrDefault(s.collection().getId(), List.of()),
                        expenseByCollection.getOrDefault(s.collection().getId(), BigDecimal.ZERO),
                        photoCountByCollection.getOrDefault(s.collection().getId(), 0),
                        commentCountByCollection.getOrDefault(s.collection().getId(), 0),
                        coverUrlByCollection.get(s.collection().getId())))
                .toList();
    }

    /** 단건(§2.3). 가족 전체 공유라 visibility 판정은 없다 — family 격리만(없으면 404). */
    public CollectionResponse get(Long id) {
        ViewerContext v = policy.viewer();
        Collection c = load(id, v.familyId());
        ZoneId zone = resolveZone(v.personId());

        List<Long> ids = List.of(id);
        BigDecimal expense = loadExpenseByCollection(v, ids).getOrDefault(id, BigDecimal.ZERO);
        int photoCount = loadPhotoCountByCollection(v, ids).getOrDefault(id, 0);
        int commentCount = loadCommentCounts(v.familyId(), ids).getOrDefault(id, 0);
        String coverUrl = loadCoverUrlByCollection(v, ids).get(id);

        return CollectionResponse.from(c, resolveTagNames(v.familyId(), loadTagIdSet(v.familyId(), id)),
                computeStatus(c, zone, Instant.now()),
                List.copyOf(memberIdSet(v.familyId(), id)), guestNameList(v.familyId(), id),
                expense, photoCount, commentCount, coverUrl);
    }

    /**
     * [UX-D C1·C2] 대표 사진 지정/해제. {@code photoId=null}이면 해제. 지정 시 4조건(같은 가족·삭제
     * 안 됨·이 이벤트 소속·요청자가 볼 수 있음) 검증 — 위반 시 400 {@code INVALID_COVER_PHOTO}.
     */
    @Transactional
    public CollectionResponse setCover(Long id, @Nullable Long photoId) {
        ViewerContext v = policy.viewer();
        Collection collection = load(id, v.familyId());
        if (photoId != null) {
            validateCoverPhoto(v, collection, photoId);
        }
        collection.changeCoverPhoto(photoId);
        // [UX-D] cover_photo_id UPDATE를 먼저 flush해야 바로 아래 selectCoverPhotoByCollection(MyBatis,
        // 별도 SQL)이 방금 바뀐 값을 본다 — JPA dirty-check는 raw SQL 실행 전에 자동 flush하지 않는다.
        collectionRepository.saveAndFlush(collection);

        ZoneId zone = resolveZone(v.personId());
        List<Long> ids = List.of(id);
        BigDecimal expense = loadExpenseByCollection(v, ids).getOrDefault(id, BigDecimal.ZERO);
        int photoCount = loadPhotoCountByCollection(v, ids).getOrDefault(id, 0);
        int commentCount = loadCommentCounts(v.familyId(), ids).getOrDefault(id, 0);
        String coverUrl = loadCoverUrlByCollection(v, ids).get(id);

        return CollectionResponse.from(collection, resolveTagNames(v.familyId(), loadTagIdSet(v.familyId(), id)),
                computeStatus(collection, zone, Instant.now()),
                List.copyOf(memberIdSet(v.familyId(), id)), guestNameList(v.familyId(), id),
                expense, photoCount, commentCount, coverUrl);
    }

    /** C2 네 조건: ①같은 가족 ②삭제 안 됨(①②는 findByIdAndFamilyId가 보장) ③이 이벤트 소속 ④볼 수 있음. */
    private void validateCoverPhoto(ViewerContext v, Collection collection, Long photoId) {
        Photo photo = photoRepository.findByIdAndFamilyId(photoId, v.familyId())
                .orElseThrow(() -> invalidCoverPhoto());
        if (!belongsToCollection(v.familyId(), collection.getId(), photo)) {
            throw invalidCoverPhoto();
        }
        if (!canViewPhoto(v, photo)) {
            throw invalidCoverPhoto();
        }
    }

    private boolean belongsToCollection(Long familyId, Long collectionId, Photo photo) {
        if (collectionId.equals(photo.getCollectionId())) {
            return true;
        }
        if (photo.getDiaryId() == null) {
            return false;
        }
        return diaryRepository.findByIdAndFamilyId(photo.getDiaryId(), familyId)
                .map(Diary::getCollectionId)
                .map(collectionId::equals)
                .orElse(false);
    }

    /** standalone(diary_id null)은 작성자 본인만, 기록에 붙었으면 그 기록의 visibility(VisibilityGuard, TimelineMapper와 같은 규칙). */
    private boolean canViewPhoto(ViewerContext v, Photo photo) {
        if (photo.getDiaryId() == null) {
            return photo.getCreatedBy() != null && photo.getCreatedBy().equals(v.personId());
        }
        return diaryRepository.findByIdAndFamilyId(photo.getDiaryId(), v.familyId())
                .map(diary -> {
                    Set<Long> subjects = diarySubjectRepository.findByDiaryIdAndFamilyId(diary.getId(), v.familyId())
                            .stream().map(DiarySubject::getPersonId).collect(Collectors.toSet());
                    return visibilityGuard.canView(
                            new VisibleResource(diary.getVisibility(), diary.getCreatedBy(), subjects),
                            v.personId(), v.isParent());
                })
                .orElse(false);
    }

    private BusinessException invalidCoverPhoto() {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, "대표로 지정할 수 없는 사진이에요.", "INVALID_COVER_PHOTO");
    }

    /** 묶음 요약 — 연결된 거래·일정·기록·사진 집계(MyBatis). 존재/가족 검증 후 조회. */
    public CollectionSummaryResponse summary(Long id) {
        ViewerContext v = policy.viewer();
        load(id, v.familyId()); // 존재·가족 격리 검증(없으면 404)
        // 보는 사람 기준 집계 — 권한 밖 거래·일정·기록·사진은 합계/개수에서 제외(problems/12 F1)
        return summaryMapper.selectSummary(v.familyId(), id, v.personId(), v.isParent(),
                v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds());
    }

    @Transactional
    public CollectionResponse create(CollectionRequest req) {
        Long familyId = FamilyContext.getFamilyId();
        Set<Long> tagIds = new LinkedHashSet<>(req.tagIdsOrEmpty());
        validateTagsAlive(familyId, tagIds);
        List<Long> memberIds = validateAndDedupeMembers(familyId, req.memberIds());
        List<String> guestNames = validateAndDedupeGuests(req.guestNames());

        Collection collection = collectionRepository.save(new Collection(
                familyId, req.name(), req.description(), req.startedAt(), req.endedAt()));
        tagIds.forEach(tagId -> collectionTagRepository.save(new CollectionTag(familyId, collection.getId(), tagId)));
        if (memberIds != null) {
            memberIds.forEach(pid -> memberRepository.save(new CollectionMember(familyId, collection.getId(), pid)));
        }
        if (guestNames != null) {
            guestNames.forEach(name -> guestRepository.save(new CollectionGuest(familyId, collection.getId(), name)));
        }

        ZoneId zone = resolveZone(FamilyContext.getPersonId());
        return CollectionResponse.from(collection, resolveTagNames(familyId, tagIds),
                computeStatus(collection, zone, Instant.now()),
                memberIds == null ? List.of() : memberIds,
                guestNames == null ? List.of() : guestNames);
    }

    @Transactional
    public CollectionResponse update(Long id, CollectionRequest req) {
        Long familyId = FamilyContext.getFamilyId();
        Collection collection = load(id, familyId);
        Set<Long> tagIds = new LinkedHashSet<>(req.tagIdsOrEmpty());
        validateTagsAlive(familyId, tagIds);
        List<Long> memberIds = validateAndDedupeMembers(familyId, req.memberIds());
        List<String> guestNames = validateAndDedupeGuests(req.guestNames());

        collection.update(req.name(), req.description(), req.startedAt(), req.endedAt());
        syncTags(familyId, id, tagIds);
        if (memberIds != null) {
            syncMembers(familyId, id, new LinkedHashSet<>(memberIds));
        }
        if (guestNames != null) {
            syncGuests(familyId, id, new LinkedHashSet<>(guestNames));
        }

        ZoneId zone = resolveZone(FamilyContext.getPersonId());
        List<Long> finalMemberIds = memberIds != null ? memberIds : List.copyOf(memberIdSet(familyId, id));
        List<String> finalGuestNames = guestNames != null ? guestNames : guestNameList(familyId, id);
        return CollectionResponse.from(collection, resolveTagNames(familyId, tagIds),
                computeStatus(collection, zone, Instant.now()), finalMemberIds, finalGuestNames);
    }

    @Transactional
    public void delete(Long id) {
        Long familyId = FamilyContext.getFamilyId();
        Collection collection = load(id, familyId);
        collectionTagRepository.findByCollectionIdAndFamilyId(id, familyId)
                .forEach(ct -> softDeleteSupport.softDelete(ct, collectionTagRepository));
        memberRepository.findByCollectionIdAndFamilyId(id, familyId)
                .forEach(m -> softDeleteSupport.softDelete(m, memberRepository));
        guestRepository.findByCollectionIdAndFamilyId(id, familyId)
                .forEach(g -> softDeleteSupport.softDelete(g, guestRepository));
        softDeleteSupport.softDelete(collection, collectionRepository);
        // 과거 참조(거래·일정 등)의 collection_id 는 보존(이력) — 신규 입력 선택지에서만 제외
    }

    private Collection load(Long id, Long familyId) {
        return collectionRepository.findByIdAndFamilyId(id, familyId)
                .orElseThrow(() -> NotFoundException.of("이벤트", id));
    }

    // ---- 상태(V4) ----

    /** ONGOING(시작 ≤ 지금 ≤ 끝, 끝이 없으면 시작한 날 하루) / UPCOMING / PAST / UNDATED(시작 없음). */
    private CollectionStatus computeStatus(Collection c, ZoneId zone, Instant now) {
        Instant start = c.getStartedAt();
        if (start == null) {
            return CollectionStatus.UNDATED;
        }
        if (now.isBefore(start)) {
            return CollectionStatus.UPCOMING;
        }
        Instant end = c.getEndedAt();
        if (end != null) {
            return now.isAfter(end) ? CollectionStatus.PAST : CollectionStatus.ONGOING;
        }
        LocalDate startDate = start.atZone(zone).toLocalDate();
        Instant dayEnd = startDate.plusDays(1).atStartOfDay(zone).toInstant();
        return now.isBefore(dayEnd) ? CollectionStatus.ONGOING : CollectionStatus.PAST;
    }

    private int statusRank(CollectionStatus status) {
        return switch (status) {
            case ONGOING -> 0;
            case UPCOMING -> 1;
            case PAST -> 2;
            case UNDATED -> 3;
        };
    }

    /** 그룹 내 정렬: UPCOMING=시작 오름차순, PAST=시작 내림차순, UNDATED=id 내림차순(ONGOING 은 임의=시작 오름차순). */
    private int compareWithinGroup(Collection a, Collection b, CollectionStatus status) {
        return switch (status) {
            case ONGOING, UPCOMING -> a.getStartedAt().compareTo(b.getStartedAt());
            case PAST -> b.getStartedAt().compareTo(a.getStartedAt());
            case UNDATED -> Long.compare(b.getId(), a.getId());
        };
    }

    private boolean matchesYear(Collection c, ZoneId zone, int year) {
        return c.getStartedAt() != null && c.getStartedAt().atZone(zone).getYear() == year;
    }

    private @Nullable CollectionStatus parseStatus(@Nullable String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return CollectionStatus.valueOf(status.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException("status 는 ONGOING/UPCOMING/PAST/UNDATED 만 허용됩니다.");
        }
    }

    private ZoneId resolveZone(Long personId) {
        return personRepository.findById(personId)
                .map(Person::getTimezone)
                .map(ZoneId::of)
                .orElse(ZoneId.of(DEFAULT_ZONE));
    }

    private record Scored(Collection collection, CollectionStatus status) {
    }

    // ---- 집계(V5) ----

    private Map<Long, BigDecimal> loadExpenseByCollection(ViewerContext v, List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return summaryMapper.selectVisibleExpenseByCollection(v.familyId(), v.personId(), v.isParent(),
                        v.parentPersonIds(), v.openChildIds(), v.viewAllAccountIds(), ids).stream()
                .collect(Collectors.toMap(CollectionExpenseRow::collectionId, CollectionExpenseRow::expense));
    }

    private Map<Long, Integer> loadPhotoCountByCollection(ViewerContext v, List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return summaryMapper.selectPhotoCountByCollection(v.familyId(), v.personId(), v.isParent(), ids).stream()
                .collect(Collectors.toMap(CollectionPhotoCountRow::collectionId, CollectionPhotoCountRow::photoCount));
    }

    /** [UX-D C3·C4] 이벤트별 커버 사진 1장 → 서명 URL. 쿼리 한 번, N+1 없음. */
    private Map<Long, String> loadCoverUrlByCollection(ViewerContext v, List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return summaryMapper.selectCoverPhotoByCollection(v.familyId(), v.personId(), v.isParent(), ids).stream()
                .collect(Collectors.toMap(CollectionCoverRow::collectionId, row -> signedPhotoUrl(row.photoId())));
    }

    private String signedPhotoUrl(Long photoId) {
        long exp = urlSigner.expiryEpochSecond();
        return "/api/v1/photos/" + photoId + "/raw?exp=" + exp + "&sig=" + urlSigner.sign(photoId, exp);
    }

    /** [S8, architecture/39 K13] EVENT 자체의 코멘트 수 — 단일 GROUP BY(목록은 1번, N+1 금지). */
    private Map<Long, Integer> loadCommentCounts(Long familyId, List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return commentRepository.countByTargets(familyId, CommentTargetType.EVENT, ids).stream()
                .collect(Collectors.toMap(CommentCountRow::targetId, row -> row.count().intValue()));
    }

    // ---- 참여자(member, V2) ----

    /** null 이면 null(유지), 아니면 검증(같은 가족 구성원) + distinct 결과. */
    private @Nullable List<Long> validateAndDedupeMembers(Long familyId, @Nullable List<Long> memberIds) {
        if (memberIds == null) {
            return null;
        }
        List<Long> distinct = memberIds.stream().distinct().toList();
        for (Long personId : distinct) {
            if (!membershipRepository.existsByFamily_IdAndPerson_Id(familyId, personId)) {
                throw new BusinessException("가족 구성원만 참여자로 고를 수 있어요.");
            }
        }
        return distinct;
    }

    private void syncMembers(Long familyId, Long collectionId, Set<Long> target) {
        List<CollectionMember> existing = memberRepository.findByCollectionIdAndFamilyId(collectionId, familyId);
        Set<Long> existingIds = existing.stream().map(CollectionMember::getPersonId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        existing.stream().filter(m -> !target.contains(m.getPersonId()))
                .forEach(m -> softDeleteSupport.softDelete(m, memberRepository));
        target.stream().filter(pid -> !existingIds.contains(pid))
                .forEach(pid -> memberRepository.save(new CollectionMember(familyId, collectionId, pid)));
    }

    private Set<Long> memberIdSet(Long familyId, Long collectionId) {
        return memberRepository.findByCollectionIdAndFamilyId(collectionId, familyId).stream()
                .map(CollectionMember::getPersonId).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private Map<Long, Set<Long>> loadMemberIdSets(Long familyId, List<Long> collectionIds) {
        return memberRepository.findByCollectionIdInAndFamilyId(collectionIds, familyId).stream()
                .collect(Collectors.groupingBy(CollectionMember::getCollectionId,
                        Collectors.mapping(CollectionMember::getPersonId, Collectors.toCollection(LinkedHashSet::new))));
    }

    // ---- 게스트(guest, V3) ----

    /** null 이면 null(유지), 아니면 검증(공백 금지·30자 이하) + 공백 제거 후 중복 합침. */
    private @Nullable List<String> validateAndDedupeGuests(@Nullable List<String> guestNames) {
        if (guestNames == null) {
            return null;
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String raw : guestNames) {
            String trimmed = raw == null ? "" : raw.trim();
            if (trimmed.isEmpty()) {
                throw new BusinessException("게스트 이름을 입력하세요.");
            }
            if (trimmed.length() > 30) {
                throw new BusinessException("게스트 이름은 30자 이하여야 합니다.");
            }
            distinct.add(trimmed);
        }
        return List.copyOf(distinct);
    }

    private void syncGuests(Long familyId, Long collectionId, Set<String> target) {
        List<CollectionGuest> existing = guestRepository.findByCollectionIdAndFamilyId(collectionId, familyId);
        Set<String> existingNames = existing.stream().map(CollectionGuest::getName)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        existing.stream().filter(g -> !target.contains(g.getName()))
                .forEach(g -> softDeleteSupport.softDelete(g, guestRepository));
        target.stream().filter(name -> !existingNames.contains(name))
                .forEach(name -> guestRepository.save(new CollectionGuest(familyId, collectionId, name)));
    }

    private List<String> guestNameList(Long familyId, Long collectionId) {
        return guestRepository.findByCollectionIdAndFamilyId(collectionId, familyId).stream()
                .map(CollectionGuest::getName).toList();
    }

    private Map<Long, List<String>> loadGuestNameLists(Long familyId, List<Long> collectionIds) {
        return guestRepository.findByCollectionIdInAndFamilyId(collectionIds, familyId).stream()
                .collect(Collectors.groupingBy(CollectionGuest::getCollectionId,
                        Collectors.mapping(CollectionGuest::getName, Collectors.toList())));
    }

    // ---- 태그 ----

    private void validateTagsAlive(Long familyId, Set<Long> tagIds) {
        if (tagIds.isEmpty()) {
            return;
        }
        if (tagRepository.findByIdInAndFamilyId(tagIds, familyId).size() != tagIds.size()) {
            throw new BusinessException("태그가 존재하지 않거나 삭제되었습니다.");
        }
    }

    private void syncTags(Long familyId, Long collectionId, Set<Long> target) {
        List<CollectionTag> existing = collectionTagRepository.findByCollectionIdAndFamilyId(collectionId, familyId);
        Set<Long> existingIds = existing.stream().map(CollectionTag::getTagId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        existing.stream().filter(ct -> !target.contains(ct.getTagId()))
                .forEach(ct -> softDeleteSupport.softDelete(ct, collectionTagRepository));
        target.stream().filter(tagId -> !existingIds.contains(tagId))
                .forEach(tagId -> collectionTagRepository.save(new CollectionTag(familyId, collectionId, tagId)));
    }

    private List<String> resolveTagNames(Long familyId, Set<Long> tagIds) {
        if (tagIds.isEmpty()) {
            return List.of();
        }
        return tagRepository.findByIdInAndFamilyId(tagIds, familyId).stream().map(Tag::getName).toList();
    }

    private Set<Long> loadTagIdSet(Long familyId, Long collectionId) {
        return collectionTagRepository.findByCollectionIdAndFamilyId(collectionId, familyId).stream()
                .map(CollectionTag::getTagId).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private Map<Long, List<String>> loadTagNames(Long familyId, List<Long> collectionIds) {
        List<CollectionTag> links = collectionTagRepository.findByCollectionIdInAndFamilyId(collectionIds, familyId);
        if (links.isEmpty()) {
            return Map.of();
        }
        Set<Long> tagIds = links.stream().map(CollectionTag::getTagId).collect(Collectors.toSet());
        Map<Long, String> nameById = tagRepository.findByIdInAndFamilyId(tagIds, familyId).stream()
                .collect(Collectors.toMap(Tag::getId, Tag::getName));
        return links.stream()
                .filter(ct -> nameById.containsKey(ct.getTagId()))
                .collect(Collectors.groupingBy(CollectionTag::getCollectionId,
                        Collectors.mapping(ct -> nameById.get(ct.getTagId()), Collectors.toList())));
    }

    private Map<Long, Set<Long>> loadTagIds(Long familyId, List<Long> collectionIds) {
        return collectionTagRepository.findByCollectionIdInAndFamilyId(collectionIds, familyId).stream()
                .collect(Collectors.groupingBy(CollectionTag::getCollectionId,
                        Collectors.mapping(CollectionTag::getTagId, Collectors.toCollection(LinkedHashSet::new))));
    }
}
