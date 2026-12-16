package com.familyos.notification.service;

import com.familyos.comment.event.CommentCreatedEvent;
import com.familyos.comment.event.CommentMentionAddedEvent;
import com.familyos.ledger.dto.LimitWarning;
import com.familyos.ledger.entity.Account;
import com.familyos.ledger.entity.Transaction;
import com.familyos.ledger.entity.TransactionType;
import com.familyos.ledger.repository.AccountRepository;
import com.familyos.ledger.repository.TransactionRepository;
import com.familyos.notification.event.GrantChangedEvent;
import com.familyos.notification.event.TransactionDeletedEvent;
import com.familyos.notification.event.TransactionModifiedByOwnerEvent;
import com.familyos.notification.event.TransactionSavedEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * [N3] 거래·공유 저장이 알림 생성 실패로 막히면 안 된다 — {@code AFTER_COMMIT}(원 트랜잭션이 커밋된
 * 뒤에만 실행) + {@code REQUIRES_NEW}(별도 트랜잭션) + 예외를 모두 삼켜 WARN 로그만 남긴다.
 * {@code FamilyContext}에는 기대지 않는다(N4) — 이벤트가 실은 값만 쓴다.
 */
@Component
public class NotificationListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);

    private final NotificationService notificationService;
    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;

    public NotificationListener(NotificationService notificationService,
                                TransactionRepository transactionRepository,
                                AccountRepository accountRepository) {
        this.notificationService = notificationService;
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onTransactionSaved(TransactionSavedEvent e) {
        try {
            handleTransactionSaved(e);
        } catch (Exception ex) {
            log.warn("알림 생성 실패(TransactionSaved familyId={}, txId={})", e.familyId(), e.transactionId(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onTransactionDeleted(TransactionDeletedEvent e) {
        try {
            notificationService.cancelPendingForTransaction(e.familyId(), e.transactionId());
        } catch (Exception ex) {
            log.warn("알림 취소 실패(TransactionDeleted familyId={}, txId={})", e.familyId(), e.transactionId(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onGrantChanged(GrantChangedEvent e) {
        try {
            notificationService.grantChanged(e.familyId(), e.accountId(), e.granteePersonId(), e.kind(), e.actorPersonId());
        } catch (Exception ex) {
            log.warn("알림 생성 실패(GrantChanged familyId={}, accountId={})", e.familyId(), e.accountId(), ex);
        }
    }

    /** [S6 H17] 소유자 수정·삭제 알림 — S5 알림들과 섞이지 않게 전용 리스너 메서드로 둔다(problems/31 N2). */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onTransactionModifiedByOwner(TransactionModifiedByOwnerEvent e) {
        try {
            notificationService.transactionModifiedByOwner(e.familyId(), e.transactionId(), e.actorPersonId(),
                    e.authorPersonId(), e.kind(), e.changedFields(), e.label(), e.amount(), e.previousAmount());
        } catch (Exception ex) {
            log.warn("알림 생성 실패(TransactionModifiedByOwner familyId={}, txId={})", e.familyId(), e.transactionId(), ex);
        }
    }

    /** [S8, architecture/39 K9·K12] 코멘트 생성 — COMMENT_ADDED 와 COMMENT_MENTION 둘 다, 각자 try/catch. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onCommentCreated(CommentCreatedEvent e) {
        try {
            notificationService.commentAdded(e.familyId(), e.commentId(), e.targetType(), e.targetId(),
                    e.actorPersonId(), e.mentionPersonIds());
        } catch (Exception ex) {
            log.warn("알림 생성 실패(CommentAdded familyId={}, commentId={})", e.familyId(), e.commentId(), ex);
        }
        try {
            notificationService.commentMention(e.familyId(), e.commentId(), e.targetType(), e.targetId(),
                    e.actorPersonId(), e.mentionPersonIds());
        } catch (Exception ex) {
            log.warn("알림 생성 실패(CommentMention familyId={}, commentId={})", e.familyId(), e.commentId(), ex);
        }
    }

    /** [S8, K9] 코멘트 수정으로 새로 추가된 멘션 — COMMENT_MENTION만(ADDED 는 다시 안 보낸다). */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onCommentMentionAdded(CommentMentionAddedEvent e) {
        try {
            notificationService.commentMention(e.familyId(), e.commentId(), e.targetType(), e.targetId(),
                    e.actorPersonId(), e.newMentionPersonIds());
        } catch (Exception ex) {
            log.warn("알림 생성 실패(CommentMentionAdded familyId={}, commentId={})", e.familyId(), e.commentId(), ex);
        }
    }

    private void handleTransactionSaved(TransactionSavedEvent e) {
        if (e.created()) {
            handleSharedSpend(e);
        }
        for (LimitWarning w : e.warnings()) {
            handleLimitWarning(e, w);
        }
    }

    /** [N5] 생성만, EXPENSE, 출금 계좌에 작성자(본인 아님) grant가 있을 때만 소유자에게. */
    private void handleSharedSpend(TransactionSavedEvent e) {
        Transaction tx = transactionRepository.findByIdAndFamilyId(e.transactionId(), e.familyId()).orElse(null);
        if (tx == null || tx.getTransactionType() != TransactionType.EXPENSE || tx.getSourceAccountId() == null) {
            return;
        }
        Account account = accountRepository.findByIdAndFamilyId(tx.getSourceAccountId(), e.familyId()).orElse(null);
        Long ownerId = account == null ? null : account.getOwnerPersonId();
        if (account == null || ownerId == null || ownerId.equals(e.writerPersonId())) {
            return; // 공용 계좌(ownerId=null)는 grant 자체가 없어 자동 제외, 소유자 본인 지출도 제외.
        }
        notificationService.sharedSpend(e.familyId(), ownerId, e.writerPersonId(), tx, account);
    }

    /** [N7] 경고가 있으면(생성·수정 둘 다) 계좌 소유자에게 — 이 경고는 항상 writerPersonId(=grantee)의 grant에서 나온다. */
    private void handleLimitWarning(TransactionSavedEvent e, LimitWarning w) {
        Account account = accountRepository.findByIdAndFamilyId(w.accountId(), e.familyId()).orElse(null);
        @Nullable Long ownerId = account == null ? null : account.getOwnerPersonId();
        if (ownerId == null) {
            return;
        }
        notificationService.limitWarning(e.familyId(), e.transactionId(), ownerId, e.writerPersonId(), w);
    }
}
