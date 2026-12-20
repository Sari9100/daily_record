import { create } from 'zustand';

/** [UX-D V3] 뷰어가 넘겨 보는 사진 한 장. `id`는 캘린더(문자열 key)·이벤트/기록(숫자 photoId) 둘 다 올 수 있다. */
export type ViewerPhoto = {
  id: number | string;
  url: string;
  takenAt?: string | null;
  /** [V4 ③] 캘린더에서 연 사진이 기록에 속해 있으면 그 기록 id("기록 보기" 이동용). */
  diaryId?: number | null;
};

/** [V7] 이벤트에서 연 뷰어에만 대표 사진 지정/해제 버튼을 보인다. */
export type PhotoViewerContext = { type: 'event'; collectionId: number } | { type: 'calendar' } | { type: 'diary' };

type PhotoViewerState = {
  visible: boolean;
  photos: ViewerPhoto[];
  index: number;
  context: PhotoViewerContext | null;
  open: (photos: ViewerPhoto[], index: number, context?: PhotoViewerContext) => void;
  setIndex: (index: number) => void;
  close: () => void;
};

/**
 * [UX-D V3] 공용 사진 뷰어 열림 상태. 셸에 한 번만 마운트한다(`AppTabBar`의 overlays, QuickAddSheet와
 * 같은 방식) — 이벤트 타임라인·기록 상세·캘린더 사진이 모두 이 스토어로 연다.
 */
export const usePhotoViewerStore = create<PhotoViewerState>((set) => ({
  visible: false,
  photos: [],
  index: 0,
  context: null,
  open: (photos, index, context) => set({ visible: true, photos, index, context: context ?? null }),
  setIndex: (index) => set({ index }),
  close: () => set({ visible: false }),
}));
