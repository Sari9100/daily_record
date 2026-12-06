import { create } from 'zustand';

type ProfileMenuState = {
  visible: boolean;
  open: () => void;
  close: () => void;
};

/**
 * 아바타 메뉴(F6, 18번 §2.4) 열림 상태. mobile은 헤더 우측 아바타, 그 외는
 * 레일/사이드바 하단 아바타가 같은 스토어를 통해 같은 `components/ProfileMenu.tsx`를 연다.
 */
export const useProfileMenuStore = create<ProfileMenuState>((set) => ({
  visible: false,
  open: () => set({ visible: true }),
  close: () => set({ visible: false }),
}));
