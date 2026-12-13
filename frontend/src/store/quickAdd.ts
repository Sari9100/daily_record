import { create } from 'zustand';

type QuickAddState = {
  visible: boolean;
  /** [UX-5 X20] 이벤트 문맥(＋ 이 이벤트에 추가) — `openForCollection`으로만 채워진다. */
  collectionId: number | null;
  /** [UX-6b Z12] 날짜 문맥(캘린더 날짜 섹션·패널의 "＋ 추가") — `openForDate`로만 채워진다. */
  date: string | null;
  open: () => void;
  /** [UX-5 X20] 이벤트 상세의 "＋ 이 이벤트에 추가"가 연다 — 시트가 그 이벤트 문맥으로 연다. */
  openForCollection: (id: number) => void;
  /** [UX-6b Z12] 캘린더 날짜 섹션/패널의 "＋ 추가"가 연다 — 시트가 그 날짜 문맥으로 연다. */
  openForDate: (date: string) => void;
  close: () => void;
};

/**
 * ＋ 빠른 추가 시트 열림 상태(18번 §2.5). 열리는 경로가 셋(하단 ＋, 레일 ＋, 사이드바 "새로 만들기")이라
 * 이 스토어 하나로 묶고, 시트(`components/QuickAddSheet.tsx`)는 셸에 한 번만 렌더한다.
 *
 * [UX-5 X20·UX-6b Z12] `open`의 시그니처는 바꾸지 않는다 — `AppTabBar.tsx`가 `onPress={openQuickAdd}`로
 * 넘겨 이벤트 객체가 첫 인자로 들어오기 때문이다(그래서 인자를 받지 않는다). 문맥은 `collectionId`·`date`
 * 로만 전달하고, `open()`은 둘 다 항상 비운다. `openForCollection`·`openForDate`는 서로 배타적(마지막
 * 호출만 문맥으로 남는다 — 둘 다 상대 문맥을 null로 지운다). 데스크톱 2단(경로가 `/events`·`/calendar`라
 * 경로만으로 문맥을 모른다)에서도 이 둘을 쓰면 문맥이 유지된다.
 */
export const useQuickAddStore = create<QuickAddState>((set) => ({
  visible: false,
  collectionId: null,
  date: null,
  open: () => set({ visible: true, collectionId: null, date: null }),
  openForCollection: (id) => set({ visible: true, collectionId: id, date: null }),
  openForDate: (date) => set({ visible: true, collectionId: null, date }),
  close: () => set({ visible: false }),
}));
