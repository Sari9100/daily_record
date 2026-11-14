import { create } from 'zustand';
import { format } from 'date-fns';

/** 달력 조작(날짜 선택/월 이동) 후 이 시간(ms) 동안 무조작이면 오늘로 복귀한다. */
const RETURN_TO_TODAY_MS = 90_000;

function todayStr(): string {
  return format(new Date(), 'yyyy-MM-dd');
}

type StandbyState = {
  /** 선택한 날짜(yyyy-MM-dd). Agenda/Todo가 이 날짜 기준으로 조회한다. */
  selectedDate: string;
  /** 달력이 보여주는 달. */
  viewMonth: Date;
  selectDate: (date: string) => void;
  setViewMonth: (month: Date) => void;
  resetToToday: () => void;

  /** 다음 전송 때 afterId로 사용할, 지금까지 조회한 가장 최근 메시지 id. */
  lastSeenMessageId: number;
  /** 응답을 기다리는 중인지(2초 폴링 vs 30초 폴링 전환용). */
  waitingForReply: boolean;
  /** 길게 누르기로 Hermes 입력창에 채울 초안 텍스트(없으면 null). */
  draftText: string | null;

  markSent: (messageId: number) => void;
  markSeen: (latestId: number) => void;
  setDraftText: (text: string | null) => void;
};

let returnTimer: ReturnType<typeof setTimeout> | null = null;

function clearReturnTimer() {
  if (returnTimer) {
    clearTimeout(returnTimer);
    returnTimer = null;
  }
}

function scheduleReturn(run: () => void) {
  clearReturnTimer();
  returnTimer = setTimeout(run, RETURN_TO_TODAY_MS);
}

/**
 * StandBy 대시보드 전용 공유 상태(Zustand, store/auth.ts와 동일 패턴). Calendar(좌)가 쓰고
 * Agenda/Todo(우)가 읽는 selectedDate/viewMonth를 패널 경계 없이 공유한다 — 서버 데이터
 * 자체(일정/할일 목록)는 TanStack Query 캐시가 쿼리키 일치로 이미 공유하므로 여기 중복
 * 보관하지 않는다(단순화).
 */
export const useStandbyStore = create<StandbyState>((set, get) => ({
  selectedDate: todayStr(),
  viewMonth: new Date(),

  selectDate: (date) => {
    set({ selectedDate: date });
    scheduleReturn(get().resetToToday);
  },
  setViewMonth: (month) => {
    set({ viewMonth: month });
    scheduleReturn(get().resetToToday);
  },
  resetToToday: () => {
    clearReturnTimer();
    set({ selectedDate: todayStr(), viewMonth: new Date() });
  },

  lastSeenMessageId: 0,
  waitingForReply: false,
  draftText: null,

  markSent: (messageId) => set({ lastSeenMessageId: messageId, waitingForReply: true }),
  markSeen: (latestId) => set((state) => ({
    lastSeenMessageId: Math.max(state.lastSeenMessageId, latestId),
    waitingForReply: false,
  })),
  setDraftText: (draftText) => set({ draftText }),
}));
