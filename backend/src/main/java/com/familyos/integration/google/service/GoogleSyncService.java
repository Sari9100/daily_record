package com.familyos.integration.google.service;

import com.familyos.common.audit.SoftDeleteSupport;
import com.familyos.common.context.AuthUser;
import com.familyos.common.context.FamilyContext;
import com.familyos.common.domain.Visibility;
import com.familyos.common.error.BusinessException;
import com.familyos.common.error.NotFoundException;
import com.familyos.integration.google.client.GoogleCalendarClient;
import com.familyos.integration.google.client.SyncTokenExpiredException;
import com.familyos.integration.google.crypto.TokenCipher;
import com.familyos.integration.google.dto.GoogleEvent;
import com.familyos.integration.google.dto.GoogleEventsResponse;
import com.familyos.integration.google.dto.GoogleSyncResult;
import com.familyos.integration.google.dto.MappedSchedule;
import com.familyos.integration.google.entity.GoogleSyncState;
import com.familyos.integration.google.oauth.GoogleOAuthClient;
import com.familyos.integration.google.oauth.GoogleTokenRevokedException;
import com.familyos.integration.google.repository.GoogleSyncStateRepository;
import com.familyos.schedule.entity.Schedule;
import com.familyos.schedule.entity.ScheduleType;
import com.familyos.schedule.entity.SyncStatus;
import com.familyos.schedule.repository.ScheduleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * 구글→우리 읽기 동기화 (docs/08 §1-3/1-4). 전체 동기화(최초) + 증분(syncToken).
 * 410(syncToken 만료) → 전체 재동기화 폴백. 페이지네이션 지원.
 *
 * <p>유입 일정: visibility 기본 PRIVATE, scheduleType EVENT, author=현재 사용자(수동 트리거가 JWT).
 * google_event_id 로 upsert, status=cancelled → soft-delete.
 */
@Service
public class GoogleSyncService {

    private static final String CALENDAR = "primary";

    private enum Outcome { CREATED, UPDATED, DELETED, SKIPPED }

    private final GoogleSyncStateRepository syncStateRepository;
    private final GoogleOAuthClient oauthClient;
    private final TokenCipher tokenCipher;
    private final GoogleCalendarClient calendarClient;
    private final GoogleEventMapper mapper;
    private final ScheduleRepository scheduleRepository;
    private final SoftDeleteSupport softDeleteSupport;

    public GoogleSyncService(GoogleSyncStateRepository syncStateRepository,
                             GoogleOAuthClient oauthClient,
                             TokenCipher tokenCipher,
                             GoogleCalendarClient calendarClient,
                             GoogleEventMapper mapper,
                             ScheduleRepository scheduleRepository,
                             SoftDeleteSupport softDeleteSupport) {
        this.syncStateRepository = syncStateRepository;
        this.oauthClient = oauthClient;
        this.tokenCipher = tokenCipher;
        this.calendarClient = calendarClient;
        this.mapper = mapper;
        this.scheduleRepository = scheduleRepository;
        this.softDeleteSupport = softDeleteSupport;
    }

    /** 현재 로그인 사용자의 구글 캘린더 동기화(수동 트리거). */
    @Transactional(noRollbackFor = BusinessException.class)
    public GoogleSyncResult syncForCurrentUser() {
        AuthUser user = FamilyContext.require();
        GoogleSyncState state = syncStateRepository
                .findByPersonIdAndGoogleCalendarId(user.personId(), CALENDAR)
                .orElseThrow(() -> new NotFoundException("구글 캘린더 연동이 없습니다. 먼저 연결하세요."));
        if (state.getRefreshTokenEnc() == null) {
            throw new BusinessException("구글 연동이 해제되었습니다. 다시 연결해주세요.");
        }

        String refreshToken = tokenCipher.decrypt(state.getRefreshTokenEnc());
        String accessToken;
        try {
            accessToken = oauthClient.refreshAccessToken(refreshToken).accessToken();
        } catch (GoogleTokenRevokedException e) {
            state.disconnect();
            throw new BusinessException("구글 연동 토큰이 만료되었습니다. 다시 구글 계정을 연결해주세요.");
        }
        Long familyId = user.familyId();

        if (state.getSyncToken() == null) {
            return runSync(state, familyId, accessToken, true);
        }
        try {
            return runSync(state, familyId, accessToken, false);
        } catch (SyncTokenExpiredException e) {
            return runSync(state, familyId, accessToken, true); // 410 → 전체 재동기화
        }
    }

    private GoogleSyncResult runSync(GoogleSyncState state, Long familyId, String accessToken, boolean full) {
        String syncToken = full ? null : state.getSyncToken();
        boolean showDeleted = !full;
        Instant now = Instant.now();
        int created = 0, updated = 0, deleted = 0;
        String pageToken = null;
        String nextSyncToken = null;

        do {
            // 첫 페이지만 syncToken, 이후엔 pageToken 만(구글은 둘 동시 지정 불가)
            String tokenForSync = (pageToken == null) ? syncToken : null;
            GoogleEventsResponse page = calendarClient.listEvents(accessToken, CALENDAR, tokenForSync, pageToken, showDeleted);
            for (GoogleEvent ev : page.itemsOrEmpty()) {
                switch (applyEvent(ev, familyId, now)) {
                    case CREATED -> created++;
                    case UPDATED -> updated++;
                    case DELETED -> deleted++;
                    case SKIPPED -> { }
                }
            }
            pageToken = page.nextPageToken();
            if (page.nextSyncToken() != null) {
                nextSyncToken = page.nextSyncToken();
            }
        } while (pageToken != null);

        if (full) {
            state.markFullSynced(nextSyncToken, now);
        } else {
            state.updateSyncToken(nextSyncToken, now);
        }
        return new GoogleSyncResult(full, created, updated, deleted);
    }

    private Outcome applyEvent(GoogleEvent ev, Long familyId, Instant now) {
        // soft-delete 된 일정도 찾아야 한다 — 그렇지 않으면 로컬 삭제 후 구글 쪽 변경 유입 시
        // 같은 google_event_id 로 중복 생성된다(problems/01_technical_debt_and_risks.md P1-4).
        Optional<Schedule> existing = scheduleRepository.findByGoogleEventIdAndFamilyIdIncludingDeleted(ev.id(), familyId);

        if ("cancelled".equals(ev.status())) {
            if (existing.isPresent()) {
                softDeleteSupport.softDelete(existing.get(), scheduleRepository);
                return Outcome.DELETED;
            }
            return Outcome.SKIPPED;
        }

        MappedSchedule m = mapper.map(ev);
        if (m == null) {
            return Outcome.SKIPPED;
        }
        if (existing.isPresent()) {
            Schedule s = existing.get();
            // 충돌(1-7): 로컬 미전송 변경(PENDING)이 있는데 구글도 바뀜 → last-write-wins.
            if (s.getSyncStatus() == SyncStatus.PENDING && localWinsOver(s, ev)) {
                return Outcome.SKIPPED; // 로컬이 더 최신 → 보존, PENDING 유지(다음 push 가 구글로 전송)
            }
            boolean conflict = s.getSyncStatus() == SyncStatus.PENDING; // 구글 승(또는 동시) — 내용은 구글 채택
            s.applyGoogleEvent(m.title(), m.description(), m.location(),
                    m.startedAt(), m.endedAt(), m.startDate(), m.endDate(), m.allDay(), m.recurrenceRule());
            if (conflict) {
                s.markConflict(ev.id(), now); // 자동 해결하되 흔적 남김
            } else {
                s.markGoogleSynced(ev.id(), now);
            }
            return Outcome.UPDATED;
        }
        Schedule created = new Schedule(familyId, m.title(), m.description(), m.location(),
                m.startedAt(), m.endedAt(), m.startDate(), m.endDate(), m.allDay(),
                Visibility.PRIVATE, ScheduleType.EVENT, m.recurrenceRule(), null);
        created.markGoogleSynced(ev.id(), now);
        scheduleRepository.save(created);
        return Outcome.CREATED;
    }

    /**
     * 충돌 시 로컬 승리 여부 — 로컬 마지막 수정(updated_at)이 구글 측 수정(ev.updated)보다 나중이면 로컬 승.
     * 구글 updated 가 없으면(드묾) 구글 우선으로 본다(보수적: 유입을 적용).
     */
    private boolean localWinsOver(Schedule s, GoogleEvent ev) {
        if (ev.updated() == null) {
            return false;
        }
        Instant localUpdated = s.getUpdatedAt();
        if (localUpdated == null) {
            return false;
        }
        return localUpdated.isAfter(Instant.parse(ev.updated()));
    }
}
