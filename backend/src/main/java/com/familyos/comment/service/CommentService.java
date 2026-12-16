package com.familyos.comment.service;

import com.familyos.comment.access.CommentAccessPolicy;
import com.familyos.comment.access.CommentRejectReason;
import com.familyos.comment.dto.CommentRequest;
import com.familyos.comment.dto.CommentResponse;
import com.familyos.comment.dto.CommentUpdateRequest;
import com.familyos.comment.dto.MentionableMemberResponse;
import com.familyos.comment.entity.Comment;
import com.familyos.comment.entity.CommentMention;
import com.familyos.comment.entity.CommentTargetType;
import com.familyos.comment.event.CommentCreatedEvent;
import com.familyos.comment.event.CommentMentionAddedEvent;
import com.familyos.comment.repository.CommentMentionRepository;
import com.familyos.comment.repository.CommentRepository;
import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.ErrorCode;
import com.familyos.common.error.NotFoundException;
import com.familyos.person.entity.Person;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 코멘트(architecture/39, S8). 권한은 전부 {@link CommentAccessPolicy#canSee} 에 위임한다(K1) —
 * 코멘트 자체에는 visibility 가 없다. 없는/못 보는/삭제된 대상은 모두 404(K3, 설계 문서의
 * {@code COMMENT_TARGET_DELETED} 422 는 쓰지 않는다 — soft-delete된 대상은 JPA 가 이미 가린다).
 */
@Service
@Transactional(readOnly = true)
public class CommentService {

    private static final int RATE_LIMIT_WINDOW_SECONDS = 60;
    private static final int RATE_LIMIT_COUNT = 10;
    private static final int DEFAULT_PAGE_SIZE = 30;
    private static final int MAX_PAGE_SIZE = 100;

    private final CommentRepository commentRepository;
    private final CommentMentionRepository mentionRepository;
    private final CommentAccessPolicy accessPolicy;
    private final FamilyMembershipRepository membershipRepository;
    private final PersonRepository personRepository;
    private final SoftDeleteSupport softDeleteSupport;
    private final ApplicationEventPublisher eventPublisher;

    public CommentService(CommentRepository commentRepository,
                          CommentMentionRepository mentionRepository,
                          CommentAccessPolicy accessPolicy,
                          FamilyMembershipRepository membershipRepository,
                          PersonRepository personRepository,
                          SoftDeleteSupport softDeleteSupport,
                          ApplicationEventPublisher eventPublisher) {
        this.commentRepository = commentRepository;
        this.mentionRepository = mentionRepository;
        this.accessPolicy = accessPolicy;
        this.membershipRepository = membershipRepository;
        this.personRepository = personRepository;
        this.softDeleteSupport = softDeleteSupport;
        this.eventPublisher = eventPublisher;
    }

    /** 쓰기 — 대상을 볼 수 있는 사람 누구나(부모의 R3 자동 열람 거래 포함, K16). */
    @Transactional
    public CommentResponse create(CommentRequest req) {
        AuthUser actor = FamilyContext.require();
        Long familyId = actor.familyId();
        if (!accessPolicy.canSee(req.targetType(), req.targetId(), familyId, actor.personId())) {
            throw hidden();
        }
        String body = validateBody(req.body());
        assertNotRateLimited(familyId, req.targetType(), req.targetId(), actor.personId());
        List<Long> mentionIds = validateMentions(req.mentionPersonIds(), req.targetType(), req.targetId(),
                familyId, actor.personId());

        Comment comment = commentRepository.save(new Comment(familyId, req.targetType(), req.targetId(), body));
        mentionIds.forEach(personId -> mentionRepository.save(new CommentMention(comment.getId(), personId)));

        eventPublisher.publishEvent(new CommentCreatedEvent(familyId, comment.getId(), req.targetType(),
                req.targetId(), actor.personId(), mentionIds));

        return toResponse(comment, mentionIds, actor.personId(), actor.isParent());
    }

    /** 수정 — 작성자 본인만(K4). */
    @Transactional
    public CommentResponse update(Long id, CommentUpdateRequest req) {
        AuthUser actor = FamilyContext.require();
        Long familyId = actor.familyId();
        Comment comment = loadVisible(id, familyId, actor.personId());
        if (!isAuthor(comment, actor.personId())) {
            throw hidden();
        }
        String body = validateBody(req.body());
        List<Long> newMentionIds = validateMentions(req.mentionPersonIds(), comment.getTargetType(),
                comment.getTargetId(), familyId, actor.personId());

        comment.edit(body, Instant.now());
        List<Long> addedMentionIds = syncMentions(comment.getId(), newMentionIds);
        if (!addedMentionIds.isEmpty()) {
            eventPublisher.publishEvent(new CommentMentionAddedEvent(familyId, comment.getId(),
                    comment.getTargetType(), comment.getTargetId(), actor.personId(), addedMentionIds));
        }

        return toResponse(comment, newMentionIds, actor.personId(), actor.isParent());
    }

    /** 삭제 — 작성자 본인, 또는 그 대상을 볼 수 있는 부모(K4). soft-delete. */
    @Transactional
    public void delete(Long id) {
        AuthUser actor = FamilyContext.require();
        Long familyId = actor.familyId();
        Comment comment = loadVisible(id, familyId, actor.personId());
        boolean allowed = isAuthor(comment, actor.personId()) || actor.isParent();
        if (!allowed) {
            throw hidden();
        }
        softDeleteSupport.softDelete(comment, commentRepository);
    }

    /** 목록 — 오래된 순, cursor(마지막 id) 초과, 기본 30건/최대 100건(K8). */
    public List<CommentResponse> list(CommentTargetType targetType, Long targetId,
                                      @Nullable Long cursor, @Nullable Integer limit) {
        AuthUser actor = FamilyContext.require();
        Long familyId = actor.familyId();
        if (!accessPolicy.canSee(targetType, targetId, familyId, actor.personId())) {
            throw hidden();
        }
        List<Comment> comments = commentRepository.findPage(familyId, targetType, targetId, cursor,
                PageRequest.of(0, clampLimit(limit)));
        if (comments.isEmpty()) {
            return List.of();
        }
        List<Long> commentIds = comments.stream().map(Comment::getId).toList();
        Map<Long, List<CommentMention>> mentionsByComment = mentionRepository.findByCommentIdIn(commentIds).stream()
                .collect(Collectors.groupingBy(CommentMention::getCommentId));

        Set<Long> nameIds = new LinkedHashSet<>();
        comments.forEach(c -> { if (c.getCreatedBy() != null) nameIds.add(c.getCreatedBy()); });
        mentionsByComment.values().forEach(ms -> ms.forEach(m -> nameIds.add(m.getPersonId())));
        Map<Long, String> names = nameOf(nameIds);

        return comments.stream()
                .map(c -> {
                    List<Long> mentionIds = mentionsByComment.getOrDefault(c.getId(), List.of()).stream()
                            .map(CommentMention::getPersonId).toList();
                    return toResponse(c, mentionIds, names, actor.personId(), actor.isParent());
                })
                .toList();
    }

    /** 멘션 가능한 구성원 — 그 대상을 볼 수 있는 같은 가족 구성원만, 본인 제외(K7). */
    public List<MentionableMemberResponse> mentionable(CommentTargetType targetType, Long targetId) {
        AuthUser actor = FamilyContext.require();
        Long familyId = actor.familyId();
        if (!accessPolicy.canSee(targetType, targetId, familyId, actor.personId())) {
            throw hidden();
        }
        return membershipRepository.findAliveByFamilyIdFetchPerson(familyId).stream()
                .filter(m -> !m.getPerson().getId().equals(actor.personId()))
                .filter(m -> accessPolicy.canSee(targetType, targetId, familyId, m.getPerson().getId()))
                .map(m -> new MentionableMemberResponse(m.getPerson().getId(), m.getPerson().getName(), m.getRole().name()))
                .toList();
    }

    // ---- 내부 ----

    private Comment loadVisible(Long id, Long familyId, Long personId) {
        Comment comment = commentRepository.findByIdAndFamilyId(id, familyId).orElseThrow(this::hidden);
        if (!accessPolicy.canSee(comment.getTargetType(), comment.getTargetId(), familyId, personId)) {
            throw hidden();
        }
        return comment;
    }

    private boolean isAuthor(Comment comment, Long personId) {
        return Objects.equals(comment.getCreatedBy(), personId);
    }

    /** [K5] 앞뒤 공백 제거 후 1~1000자. 본문은 어떤 경우에도 로그에 남기지 않는다. */
    private String validateBody(@Nullable String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > 1000) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "코멘트는 1~1000자여야 합니다.");
        }
        return trimmed;
    }

    /** [K6] 같은 작성자가 같은 대상에 60초 안에 10건을 넘기면 422. DB 카운트 기준(메모리 상태 없음). */
    private void assertNotRateLimited(Long familyId, CommentTargetType targetType, Long targetId, Long personId) {
        Instant windowStart = Instant.now().minusSeconds(RATE_LIMIT_WINDOW_SECONDS);
        long count = commentRepository.countByFamilyIdAndTargetTypeAndTargetIdAndCreatedByAndCreatedAtAfter(
                familyId, targetType, targetId, personId, windowStart);
        if (count >= RATE_LIMIT_COUNT) {
            throw BusinessException.withReason(CommentRejectReason.COMMENT_RATE_LIMITED,
                    "너무 많은 코멘트를 남겼어요. 잠시 후 다시 시도해 주세요.");
        }
    }

    /** [K7] 멘션할 수 있는 사람 = 대상을 볼 수 있는 같은 가족 구성원, 본인 제외. 위반 시 422. */
    private List<Long> validateMentions(@Nullable List<Long> raw, CommentTargetType targetType, Long targetId,
                                        Long familyId, Long actorPersonId) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<Long> distinct = raw.stream().distinct().toList();
        for (Long personId : distinct) {
            boolean valid = !personId.equals(actorPersonId)
                    && membershipRepository.existsByFamily_IdAndPerson_Id(familyId, personId)
                    && accessPolicy.canSee(targetType, targetId, familyId, personId);
            if (!valid) {
                throw BusinessException.withReason(CommentRejectReason.MENTION_NOT_ALLOWED,
                        "멘션하려는 사람이 이 대상을 볼 수 없어요.");
            }
        }
        return distinct;
    }

    /**
     * [K7] 기존 alive 멘션과 비교해 빠진 건 soft-delete, 새로 들어온 건 insert(재생성 — alive_uk).
     * 반환값은 이번에 "새로 추가된" personId 목록(수정 시 COMMENT_MENTION 전용 알림 대상, K9).
     */
    private List<Long> syncMentions(Long commentId, List<Long> target) {
        List<CommentMention> existing = mentionRepository.findByCommentId(commentId);
        Set<Long> existingIds = existing.stream().map(CommentMention::getPersonId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Instant now = Instant.now();
        existing.stream().filter(m -> !target.contains(m.getPersonId()))
                .forEach(m -> {
                    m.softDelete(now);
                    mentionRepository.save(m);
                });
        List<Long> added = target.stream().filter(pid -> !existingIds.contains(pid)).toList();
        added.forEach(pid -> mentionRepository.save(new CommentMention(commentId, pid)));
        return added;
    }

    private int clampLimit(@Nullable Integer limit) {
        if (limit == null || limit <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(limit, MAX_PAGE_SIZE);
    }

    private Map<Long, String> nameOf(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return personRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Person::getId, Person::getName));
    }

    private CommentResponse toResponse(Comment c, List<Long> mentionIds, Long viewerPersonId, boolean viewerIsParent) {
        Set<Long> nameIds = new LinkedHashSet<>(mentionIds);
        if (c.getCreatedBy() != null) {
            nameIds.add(c.getCreatedBy());
        }
        return toResponse(c, mentionIds, nameOf(nameIds), viewerPersonId, viewerIsParent);
    }

    private CommentResponse toResponse(Comment c, List<Long> mentionIds, Map<Long, String> names,
                                       Long viewerPersonId, boolean viewerIsParent) {
        List<CommentResponse.MentionRef> mentions = mentionIds.stream()
                .map(pid -> new CommentResponse.MentionRef(pid, names.getOrDefault(pid, "가족")))
                .toList();
        boolean canEdit = isAuthor(c, viewerPersonId);
        boolean canDelete = canEdit || viewerIsParent;
        return new CommentResponse(c.getId(),
                new CommentResponse.Author(c.getCreatedBy(), names.getOrDefault(c.getCreatedBy(), "가족")),
                c.getBody(), mentions, Objects.requireNonNull(c.getCreatedAt()), c.getEditedAt(), canEdit, canDelete);
    }

    private NotFoundException hidden() {
        return new NotFoundException("요청한 코멘트를 찾을 수 없습니다.");
    }
}
