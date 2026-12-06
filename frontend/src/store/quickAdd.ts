import { create } from 'zustand';

type QuickAddState = {
  visible: boolean;
  open: () => void;
  close: () => void;
};

/**
 * ＋ 빠른 추가 시트 열림 상태(18번 §2.5). 열리는 경로가 셋(하단 ＋, 레일 ＋, 사이드바 "새로 만들기")이라
 * 이 스토어 하나로 묶고, 시트(`components/QuickAddSheet.tsx`)는 셸에 한 번만 렌더한다.
 */
export const useQuickAddStore = create<QuickAddState>((set) => ({
  visible: false,
  open: () => set({ visible: true }),
  close: () => set({ visible: false }),
}));
