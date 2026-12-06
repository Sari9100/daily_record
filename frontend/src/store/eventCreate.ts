import { create } from 'zustand';

type EventCreateState = {
  visible: boolean;
  open: () => void;
  close: () => void;
};

/**
 * 이벤트 만들기 시트 열림 상태(18번 §2.6). ＋ 시트의 "이벤트" 타일과 이벤트 탭의
 * "이벤트 만들기" 버튼이 같은 시트(`components/EventCreateSheet.tsx`)를 연다.
 */
export const useEventCreateStore = create<EventCreateState>((set) => ({
  visible: false,
  open: () => set({ visible: true }),
  close: () => set({ visible: false }),
}));
