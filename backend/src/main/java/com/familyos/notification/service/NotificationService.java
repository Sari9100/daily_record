package com.familyos.notification.service;

import com.familyos.collection.entity.Collection;
import com.familyos.collection.repository.CollectionRepository;
import com.familyos.comment.access.CommentAccessPolicy;
import com.familyos.comment.entity.Comment;
import com.familyos.comment.entity.CommentTargetType;
import com.familyos.comment.repository.CommentRepository;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.error.NotFoundException;
import com.familyos.diary.entity.Diary;
import com.familyos.diary.repository.DiaryRepository;
import com.familyos.ledger.access.LedgerAccessPolicy;
import com.familyos.ledger.access.ViewerContext;
import com.familyos.ledger.dto.LimitWarning;
import com.familyos.ledger.dto.TransactionRow;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.AccountGrant;
import com.familyos.ledger.entity.AccountOwnerType;
import com.familyos.ledger.entity.Category;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.mapper.TransactionQueryMapper;
import com.familyos.ledger.repository.AccountGrantRepository;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.CategoryRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.notification.dto.NotificationResponse;
import com.familyos.notification.entity.Notification;
import com.familyos.notification.entity.NotificationType;
import com.familyos.notification.event.GrantChangedEvent;
import com.familyos.notification.event.TransactionModifiedByOwnerEvent;
import com.familyos.notification.repository.NotificationRepository;
import com.familyos.person.entity.Person;
import com.familyos.person.entity.PersonSetting;
import com.familyos.person.repository.FamilyMembershipRepository;
import com.familyos.person.repository.PersonRepository;
import com.familyos.person.repository.PersonSettingRepository;
import com.familyos.person.repository.UserAccountRepository;
import com.familyos.schedule.entity.Schedule;
import com.familyos.schedule.repository.ScheduleRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 앱 내 알림(S5, architecture/35). 조회·읽음 API(본인 기준, FamilyContext)와 생성 메서드(리스너 전용,
 * {@code FamilyContext}에 기대지 않음 — N4)를 함께 둔다.
 *
 * <p>생성 메서드들은 {@link com.familyos.notification.service.NotificationListener}의
 * {@code REQUIRES_NEW} 트랜잭션 안에서만 호출된다 — 저장 실패가 거래 저장을 막지 않는다(N3).
 */
@Service
@Transactional(readOnly = true)
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final FamilyMembershipRepository membershipRepository;
    private final UserAccountRepository userAccountRepository;
    private final PersonSettingRepository settingRepository;
    private final PersonRepository personRepository;
    private final AccountRepository accountRepository;
    private final AccountGrantRepository grantRepository;
    private final CategoryRepository categoryRepository;
    private final LedgerAccessPolicy policy;
    private final TransactionQueryMapper queryMapper;
    private final ObjectMapper objectMapper;
    private final TransactionRepository transactionRepository;
    private final ScheduleRepository scheduleRepository;
    private final DiaryRepository diaryRepository;
    private final CollectionRepository collectionRepository;
    private final CommentRepository commentRepository;
    private final CommentAccessPolicy commentAccessPolicy;

    public NotificationService(NotificationRepository notificationRepository,
                               FamilyMembershipRepository membershipRepository,
                               UserAccountRepository userAccountRepository,
                               PersonSettingRepository settingRepository,
                               PersonRepository personRepository,
                               AccountRepository accountRepository,
                               AccountGrantRepository grantRepository,
                               CategoryRepository categoryRepository,
                               LedgerAccessPolicy policy,
                               TransactionQueryMapper queryMapper,
                               ObjectMapper objectMapper,
                               TransactionRepository transactionRepository,
                               ScheduleRepository scheduleRepository,
                               DiaryRepository diaryRepository,
                               CollectionRepository collectionRepository,
                               CommentRepository commentRepository,
                               CommentAccessPolicy commentAccessPolicy) {
        this.notificationRepository = notificationRepository;
        this.membershipRepository = membershipRepository;
        this.userAccountRepository = userAccountRepository;
        this.settingRepository = settingRepository;
        this.personRepository = personRepository;
        this.accountRepository = accountRepository;
        this.grantRepository = grantRepository;
        this.categoryRepository = categoryRepository;
        this.policy = policy;
        this.queryMapper = queryMapper;
        this.objectMapper = objectMapper;
        this.transactionRepository = transactionRepository;
        this.scheduleRepository = scheduleRepository;
        this.diaryRepository = diaryRepository;
        this.collectionRepository = collectionRepository;
        this.commentRepository = commentRepository;
        this.commentAccessPolicy = commentAccessPolicy;
    }

    // ---- 조회·읽음 (본인, N12) ----

    public List<NotificationResponse> list(boolean unreadOnly, @Nullable Long cursor, @Nullable Integer limit) {
        AuthUser user = FamilyContext.require();
        int size = (limit == null || limit <= 0) ? 20 : Math.min(limit, 50);
        List<Notification> rows = notificationRepository.findVisible(
                user.familyId(), user.personId(), Instant.now(), cursor, unreadOnly, PageRequest.of(0, size));
        return rows.stream().map(this::toResponse).toList();
    }

    public long unreadCount() {
        AuthUser user = FamilyContext.require();
        return notificationRepository.countByFamilyIdAndRecipientPersonIdAndVisibleAfterLessThanEqualAndReadAtIsNull(
                user.familyId(), user.personId(), Instant.now());
    }

    @Transactional
    public NotificationResponse markRead(Long id) {
        AuthUser user = FamilyContext.require();
        Notification n = notificationRepository
                .findByIdAndFamilyIdAndRecipientPersonIdAndVisibleAfterLessThanEqual(
                        id, user.familyId(), user.personId(), Instant.now())
                .orElseThrow(() -> NotFoundException.of("알림", id));
        if (n.getReadAt() == null) {
            n.markRead(Instant.now());
        }
        return toResponse(n);
    }

    @Transactional
    public void markAllRead() {
        AuthUser user = FamilyContext.require();
        Instant now = Instant.now();
        notificationRepository
                .findByFamilyIdAndRecipientPersonIdAndVisibleAfterLessThanEqualAndReadAtIsNull(
                        user.familyId(), user.personId(), now)
                .forEach(n -> n.markRead(now));
    }

    private NotificationResponse toResponse(Notification n) {
        JsonNode payload = parsePayload(n.getPayloadJson());
        return NotificationResponse.of(n, textField(payload, "message", ""),
                longField(payload, "actorPersonId"), stringField(payload, "personName"), stringField(payload, "detail"),
                stringField(payload, "targetType"), longField(payload, "targetId"));
    }

    /** [UX-7 U3] 빈 객체 트리로 통일 — 아래 *Field 헬퍼들이 null 체크를 반복하지 않도록. */
    private JsonNode parsePayload(@Nullable String payloadJson) {
        if (payloadJson == null) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(payloadJson);
        } catch (RuntimeException e) {
            return objectMapper.createObjectNode();
        }
    }

    private String textField(JsonNode payload, String field, String fallback) {
        JsonNode v = payload.get(field);
        return v == null || v.isNull() ? fallback : v.asString();
    }

    private @Nullable String stringField(JsonNode payload, String field) {
        JsonNode v = payload.get(field);
        return v == null || v.isNull() ? null : v.asString();
    }

    private @Nullable Long longField(JsonNode payload, String field) {
        JsonNode v = payload.get(field);
        return v == null || v.isNull() ? null : v.asLong();
    }

    // ---- 생성 (리스너 전용) ----

    /** [N5] 생성만, EXPENSE, 작성자 grant, 소유자 설정·하한·마스킹·N9 자격을 모두 통과해야 만든다. */
    @Transactional
    public void sharedSpend(Long familyId, Long ownerId, Long writerPersonId, Transaction tx, Account account) {
        if (!eligibleRecipient(familyId, ownerId, writerPersonId)) {
            return;
        }
        PersonSetting ownerSetting = settingRepository.findByPersonId(ownerId).orElse(null);
        boolean notifyOn = ownerSetting == null || ownerSetting.isNotifySharedSpend();
        if (!notifyOn) {
            return;
        }
        Long minAmount = ownerSetting == null ? null : ownerSetting.getNotifyMinAmount();
        if (minAmount != null && tx.getAmount().compareTo(BigDecimal.valueOf(minAmount)) < 0) {
            return;
        }
        if (isMaskedFor(familyId, ownerId, tx.getId())) {
            return;
        }

        String writerName = nameOf(writerPersonId);
        String accountName = account.getName();
        long amount = toLong(tx.getAmount());
        String message = writerName + subjectJosa(writerName) + " " + accountName + instrumentalJosa(accountName)
                + " " + formatAmount(amount) + "원 썼어요";
        // [UX-7 U4] 세부 줄 — 메모가 있으면 메모, 없으면 카테고리명, 둘 다 없으면 null(화면이 줄 자체를 생략).
        String detail = tx.getMemo() != null && !tx.getMemo().isBlank() ? tx.getMemo() : categoryNameOf(familyId, tx.getCategoryId());
        String payload = toPayloadJson(payload(
                "message", message, "personName", writerName, "accountName", accountName, "amount", amount,
                "actorPersonId", writerPersonId, "detail", detail));
        notificationRepository.save(new Notification(familyId, ownerId, NotificationType.SHARED_ACCOUNT_SPEND,
                tx.getId(), account.getId(), payload, null, Instant.now().plusSeconds(10)));
    }

    /** [N7] dedupe 키 "{code}:{grantId}:{YYYY-MM}" — 기존 키 있으면 미생성, 동시삽입은 유니크 위반을 잡아 무시. 설정 무시. */
    @Transactional
    public void limitWarning(Long familyId, Long transactionId, Long ownerId, Long writerPersonId, LimitWarning w) {
        if (!eligibleRecipient(familyId, ownerId, null)) {
            return;
        }
        AccountGrant grant = grantRepository
                .findByFamilyIdAndAccountIdAndGranteePersonId(familyId, w.accountId(), writerPersonId)
                .orElse(null);
        if (grant == null) {
            return; // 방어적 — evaluate()가 애초에 이 grant가 있어야 경고를 만든다.
        }
        String dedupeKey = w.code() + ":" + grant.getId() + ":" + w.month();
        if (notificationRepository.existsByRecipientPersonIdAndDedupeKey(ownerId, dedupeKey)) {
            return;
        }

        Account account = accountRepository.findByIdAndFamilyId(w.accountId(), familyId).orElse(null);
        String accountName = account != null ? account.getName() : "계좌";
        // [problems/31 B1] 문장의 주어는 실제로 그 계좌를 쓴 사람(writer=grantee) — 받는 사람(소유자)이 아니다.
        String writerName = nameOf(writerPersonId);
        long used = toLong(w.used());
        boolean exceeded = LimitWarning.LIMIT_EXCEEDED.equals(w.code());
        // [UX-7 U4] 숫자는 세부 줄로 옮긴다 — 문장 자체에는 퍼센트/금액을 넣지 않는다.
        String message = exceeded
                ? writerName + "의 " + accountName + " 이번 달 한도를 넘었어요"
                : writerName + "의 " + accountName + " 이번 달 한도가 80%예요";
        String detail = formatAmount(used) + " / " + formatAmount(w.limit()) + "원";
        NotificationType type = exceeded ? NotificationType.LIMIT_EXCEEDED : NotificationType.LIMIT_NEAR;
        String payload = toPayloadJson(Map.of(
                "message", message, "personName", writerName, "accountName", accountName,
                "limit", w.limit(), "used", used, "actorPersonId", writerPersonId, "detail", detail));
        Notification n = new Notification(familyId, ownerId, type, transactionId, w.accountId(),
                payload, dedupeKey, Instant.now().plusSeconds(10));
        try {
            notificationRepository.save(n);
        } catch (DataIntegrityViolationException e) {
            // 동시 삽입 — 다른 스레드가 같은 dedupe_key로 이미 만들었다(N7).
        }
    }

    /** [N10] grant 추가·변경·해제. */
    @Transactional
    public void grantChanged(Long familyId, Long accountId, Long granteePersonId,
                             GrantChangedEvent.Kind kind, Long actorPersonId) {
        if (!eligibleRecipient(familyId, granteePersonId, actorPersonId)) {
            return;
        }
        Account account = accountRepository.findByIdAndFamilyId(accountId, familyId).orElse(null);
        String accountName = account != null ? account.getName() : "계좌";
        String actorName = nameOf(actorPersonId);

        String message;
        if (kind == GrantChangedEvent.Kind.REMOVED) {
            message = actorName + subjectJosa(actorName) + " " + accountName + " 공유를 해제했어요";
        } else {
            AccountGrant grant = grantRepository
                    .findByFamilyIdAndAccountIdAndGranteePersonId(familyId, accountId, granteePersonId)
                    .orElse(null);
            String access = grant != null && grant.isCanSpend() ? "쓰기 가능" : "보기만";
            String limitText = grant != null && grant.getMonthlyLimit() != null
                    ? "월 " + formatAmount(grant.getMonthlyLimit()) + "원"
                    : "한도 없음";
            message = actorName + subjectJosa(actorName) + " " + accountName + objectJosa(accountName)
                    + " 공유했어요 · " + access + " · " + limitText;
        }
        String payload = toPayloadJson(Map.of(
                "message", message, "personName", actorName, "accountName", accountName, "actorPersonId", actorPersonId));
        notificationRepository.save(new Notification(familyId, granteePersonId, NotificationType.GRANT_CHANGED,
                null, accountId, payload, null, Instant.now()));
    }

    /**
     * [S6 H16] 계좌 소유자가 작성자의 거래를 수정·삭제 — 받는 사람은 항상 작성자, 즉시 보인다.
     * EDITED: "{배우자}가 '{label}' 거래의 {바뀐 필드}을 수정했어요". DELETED: "{배우자}가
     * '{label} {amount}원' 거래를 삭제했어요". 복원은 이 메서드를 타지 않는다(H16, 알림 없음).
     */
    @Transactional
    public void transactionModifiedByOwner(Long familyId, Long transactionId, Long actorPersonId, Long authorPersonId,
                                           TransactionModifiedByOwnerEvent.Kind kind, List<String> changedFields,
                                           String label, BigDecimal amount, @Nullable BigDecimal previousAmount) {
        if (!eligibleRecipient(familyId, authorPersonId, actorPersonId)) {
            return;
        }
        String actorName = nameOf(actorPersonId);
        NotificationType type;
        String message;
        String detail = null;
        if (kind == TransactionModifiedByOwnerEvent.Kind.EDITED) {
            type = NotificationType.TX_EDITED_BY_OWNER;
            String fields = changedFields.stream().map(NotificationService::koreanFieldLabel)
                    .filter(s -> !s.isEmpty()).distinct().collect(Collectors.joining("·"));
            // [UX-7 U4] "거래의" 삭제.
            message = actorName + subjectJosa(actorName) + " '" + label + "' " + fields + objectJosa(fields) + " 수정했어요";
            if (changedFields.contains("amount") && previousAmount != null) {
                detail = formatAmount(toLong(previousAmount)) + " → " + formatAmount(toLong(amount)) + "원";
            }
        } else {
            type = NotificationType.TX_DELETED_BY_OWNER;
            message = actorName + subjectJosa(actorName) + " '" + label + " " + formatAmount(toLong(amount))
                    + "원' 거래를 삭제했어요";
        }
        String payload = toPayloadJson(payload("message", message, "personName", actorName,
                "actorPersonId", actorPersonId, "detail", detail));
        notificationRepository.save(new Notification(familyId, authorPersonId, type, transactionId, null,
                payload, null, Instant.now()));
    }

    /** [S6 H16] changed_fields 키 → 한국어(잠금 필드는 소유자 수정에서 애초에 바뀌지 않으므로 다루지 않는다). */
    private static String koreanFieldLabel(String field) {
        return switch (field) {
            case "amount" -> "금액";
            case "categoryId" -> "카테고리";
            case "memo" -> "메모";
            case "occurredAt" -> "날짜";
            case "tagIds" -> "태그";
            case "collectionId" -> "이벤트";
            default -> "";
        };
    }

    /**
     * [S8, architecture/39 K9·K10] 코멘트 등록 — {@code COMMENT_ADDED}. 받는 사람은 대상 작성자, 거래면
     * 개인(PERSON) 계좌 소유자(공용 계좌는 넓히지 않는다 — 배우자가 모든 공용 지출 코멘트를 받지 않게),
     * 그리고 그 대상에 코멘트한 적 있는 사람(대화 참여자). 작성자 본인·이번 코멘트로 멘션된 사람은 뺀다
     * (멘션이 우선). 받는 시점에 대상을 볼 수 있는 사람만, {@code notify_comments}가 켜진 사람만 받는다.
     */
    @Transactional
    public void commentAdded(Long familyId, Long commentId, CommentTargetType targetType, Long targetId,
                             Long actorPersonId, List<Long> mentionPersonIds) {
        Comment comment = commentRepository.findByIdAndFamilyId(commentId, familyId).orElse(null);
        if (comment == null) {
            return; // 방어적 — 커밋 사이 삭제됐으면 조용히 무시.
        }
        Set<Long> candidates = new LinkedHashSet<>();
        Long targetAuthor = targetAuthorOf(targetType, targetId, familyId);
        if (targetAuthor != null) {
            candidates.add(targetAuthor);
        }
        if (targetType == CommentTargetType.TRANSACTION) {
            candidates.addAll(personAccountOwnersOf(targetId, familyId));
        }
        candidates.addAll(commentRepository.findDistinctAuthorsByTarget(familyId, targetType, targetId));
        candidates.remove(actorPersonId);
        candidates.removeAll(mentionPersonIds);
        if (candidates.isEmpty()) {
            return;
        }

        String actorName = nameOf(actorPersonId);
        String label = targetLabel(targetType, targetId, familyId);
        String detail = truncateBody(comment.getBody());
        String message = actorName + subjectJosa(actorName) + " '" + label + "'에 코멘트를 남겼어요";
        Long transactionIdForPayload = targetType == CommentTargetType.TRANSACTION ? targetId : null;

        for (Long recipientId : candidates) {
            if (!eligibleRecipient(familyId, recipientId, actorPersonId)) {
                continue;
            }
            PersonSetting setting = settingRepository.findByPersonId(recipientId).orElse(null);
            boolean notifyOn = setting == null || setting.isNotifyComments();
            if (!notifyOn) {
                continue;
            }
            if (!commentAccessPolicy.canSee(targetType, targetId, familyId, recipientId)) {
                continue;
            }
            String payload = toPayloadJson(payload("message", message, "personName", actorName,
                    "actorPersonId", actorPersonId, "detail", detail,
                    "targetType", targetType.name(), "targetId", targetId, "commentId", commentId));
            notificationRepository.save(new Notification(familyId, recipientId, NotificationType.COMMENT_ADDED,
                    transactionIdForPayload, null, payload, null, Instant.now()));
        }
    }

    /**
     * [S8, K9·K10] 멘션 — {@code COMMENT_MENTION}. 설정과 무관하게 항상 보낸다(끌 수 없음). 생성 시(전체
     * 멘션 목록)와 수정으로 새로 추가된 멘션 둘 다 이 메서드를 쓴다(호출부가 대상 목록만 다르게 넘긴다).
     */
    @Transactional
    public void commentMention(Long familyId, Long commentId, CommentTargetType targetType, Long targetId,
                               Long actorPersonId, List<Long> mentionPersonIds) {
        if (mentionPersonIds.isEmpty()) {
            return;
        }
        Comment comment = commentRepository.findByIdAndFamilyId(commentId, familyId).orElse(null);
        if (comment == null) {
            return;
        }
        String actorName = nameOf(actorPersonId);
        String detail = truncateBody(comment.getBody());
        String message = actorName + subjectJosa(actorName) + " 코멘트에서 나를 언급했어요";
        Long transactionIdForPayload = targetType == CommentTargetType.TRANSACTION ? targetId : null;

        for (Long recipientId : mentionPersonIds) {
            if (!eligibleRecipient(familyId, recipientId, actorPersonId)) {
                continue;
            }
            if (!commentAccessPolicy.canSee(targetType, targetId, familyId, recipientId)) {
                continue;
            }
            String payload = toPayloadJson(payload("message", message, "personName", actorName,
                    "actorPersonId", actorPersonId, "detail", detail,
                    "targetType", targetType.name(), "targetId", targetId, "commentId", commentId));
            notificationRepository.save(new Notification(familyId, recipientId, NotificationType.COMMENT_MENTION,
                    transactionIdForPayload, null, payload, null, Instant.now()));
        }
    }

    /** [K10] 대상 작성자(created_by). */
    private @Nullable Long targetAuthorOf(CommentTargetType targetType, Long targetId, Long familyId) {
        return switch (targetType) {
            case TRANSACTION -> transactionRepository.findByIdAndFamilyId(targetId, familyId)
                    .map(Transaction::getCreatedBy).orElse(null);
            case SCHEDULE -> scheduleRepository.findByIdAndFamilyId(targetId, familyId)
                    .map(Schedule::getCreatedBy).orElse(null);
            case DIARY -> diaryRepository.findByIdAndFamilyId(targetId, familyId)
                    .map(Diary::getCreatedBy).orElse(null);
            case EVENT -> collectionRepository.findByIdAndFamilyId(targetId, familyId)
                    .map(Collection::getCreatedBy).orElse(null);
        };
    }

    /** [K9] 거래의 개인(PERSON) 계좌 소유자만(공용 계좌는 제외 — 부모 전원으로 넓히지 않는다). */
    private Set<Long> personAccountOwnersOf(Long transactionId, Long familyId) {
        Transaction tx = transactionRepository.findByIdAndFamilyId(transactionId, familyId).orElse(null);
        if (tx == null) {
            return Set.of();
        }
        Set<Long> owners = new LinkedHashSet<>();
        addPersonAccountOwner(owners, tx.getSourceAccountId(), familyId);
        addPersonAccountOwner(owners, tx.getTargetAccountId(), familyId);
        return owners;
    }

    private void addPersonAccountOwner(Set<Long> owners, @Nullable Long accountId, Long familyId) {
        if (accountId == null) {
            return;
        }
        Account account = accountRepository.findByIdAndFamilyId(accountId, familyId).orElse(null);
        if (account != null && account.getOwnerType() == AccountOwnerType.PERSON && account.getOwnerPersonId() != null) {
            owners.add(account.getOwnerPersonId());
        }
    }

    /** [K10] 거래=메모→카테고리→"거래"(S6 labelOf 와 같은 규칙), 일정=제목, 기록=제목(없으면 "M월 d일 기록"), 이벤트=이름. */
    private String targetLabel(CommentTargetType targetType, Long targetId, Long familyId) {
        return switch (targetType) {
            case TRANSACTION -> transactionRepository.findByIdAndFamilyId(targetId, familyId)
                    .map(tx -> transactionLabel(tx, familyId)).orElse("거래");
            case SCHEDULE -> scheduleRepository.findByIdAndFamilyId(targetId, familyId)
                    .map(Schedule::getTitle).orElse("일정");
            case DIARY -> diaryRepository.findByIdAndFamilyId(targetId, familyId)
                    .map(d -> d.getTitle() != null && !d.getTitle().isBlank() ? d.getTitle()
                            : d.getRecordedOn().getMonthValue() + "월 " + d.getRecordedOn().getDayOfMonth() + "일 기록")
                    .orElse("기록");
            case EVENT -> collectionRepository.findByIdAndFamilyId(targetId, familyId)
                    .map(Collection::getName).orElse("이벤트");
        };
    }

    /** [K10] 거래 이름(메모 → 카테고리명 → "거래", S6 labelOf 와 같은 규칙). */
    private String transactionLabel(Transaction tx, Long familyId) {
        if (tx.getMemo() != null && !tx.getMemo().isBlank()) {
            return tx.getMemo();
        }
        String category = categoryNameOf(familyId, tx.getCategoryId());
        return category != null ? category : "거래";
    }

    /** [K10] 코멘트 본문 앞 40자, 넘으면 "…". */
    private String truncateBody(String body) {
        return body.length() <= 40 ? body : body.substring(0, 40) + "…";
    }

    /** [N8] 그 거래의 "아직 안 보이는" 알림을 취소(soft-delete + dedupe 키 해제). */
    @Transactional
    public void cancelPendingForTransaction(Long familyId, Long transactionId) {
        Instant now = Instant.now();
        notificationRepository.findByFamilyIdAndTransactionIdAndVisibleAfterGreaterThan(familyId, transactionId, now)
                .forEach(n -> n.cancel(now));
    }

    // ---- 내부 ----

    /** [N9] 같은 가족 alive 멤버십 + (계정이 있으면) ACTIVE. 계정 자체가 없으면 앱을 못 쓰므로 만들지 않는다. writerId 와 같으면 제외. */
    private boolean eligibleRecipient(Long familyId, Long recipientId, @Nullable Long writerId) {
        if (writerId != null && writerId.equals(recipientId)) {
            return false;
        }
        if (!membershipRepository.existsByFamily_IdAndPerson_Id(familyId, recipientId)) {
            return false;
        }
        var accounts = userAccountRepository.findByPerson_IdIn(List.of(recipientId));
        return !accounts.isEmpty() && accounts.get(0).isActive();
    }

    /** [N5(c)·N6] 받는 사람(ownerId) 시점 — 기존 단건 조회와 같은 조각(findVisibleRow)으로 마스킹 판정. */
    private boolean isMaskedFor(Long familyId, Long ownerId, Long transactionId) {
        ViewerContext ownerView = policy.viewerFor(familyId, ownerId);
        TransactionRow row = queryMapper.findVisibleRow(ownerView.familyId(), ownerView.personId(), ownerView.isParent(),
                ownerView.parentPersonIds(), ownerView.openChildIds(), ownerView.viewAllAccountIds(), transactionId);
        return row == null || row.masked();
    }

    private String nameOf(Long personId) {
        return personRepository.findById(personId).map(Person::getName).orElse("가족");
    }

    private String toPayloadJson(Map<String, Object> fields) {
        try {
            return objectMapper.writeValueAsString(fields);
        } catch (RuntimeException e) {
            return "{}";
        }
    }

    /**
     * [UX-7 U3] {@code Map.of(...)}는 null 값을 허용하지 않는데, {@code detail} 등 일부 키는 null일 수
     * 있다 — null인 키는 그냥 맵에서 뺀다(조회 때 키 없음과 명시적 null은 같은 결과라 차이가 없다).
     */
    private static Map<String, Object> payload(Object... keyValues) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            Object value = keyValues[i + 1];
            if (value != null) {
                map.put((String) keyValues[i], value);
            }
        }
        return map;
    }

    private @Nullable String categoryNameOf(Long familyId, @Nullable Long categoryId) {
        return categoryId == null ? null
                : categoryRepository.findByIdAndFamilyId(categoryId, familyId).map(Category::getName).orElse(null);
    }

    private static long toLong(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).longValue();
    }

    private static String formatAmount(long amount) {
        return String.format(Locale.US, "%,d", amount);
    }

    // ---- [N11] 한국어 조사 — 메시지는 서버가 만든 시점에 저장하므로 서버에서 직접 고른다(frontend lib/josa.ts와 같은 규칙). ----

    private static @Nullable Boolean hasFinalConsonant(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        int code = trimmed.codePointAt(trimmed.length() - 1);
        if (code < 0xAC00 || code > 0xD7A3) {
            return null;
        }
        return (code - 0xAC00) % 28 != 0;
    }

    private static String subjectJosa(String name) {
        Boolean fc = hasFinalConsonant(name);
        return fc == null ? "이(가)" : (fc ? "이" : "가");
    }

    private static String objectJosa(String name) {
        Boolean fc = hasFinalConsonant(name);
        return fc == null ? "을(를)" : (fc ? "을" : "를");
    }

    private static String instrumentalJosa(String name) {
        Boolean fc = hasFinalConsonant(name);
        return fc == null ? "으로(로)" : (fc ? "으로" : "로");
    }
}
