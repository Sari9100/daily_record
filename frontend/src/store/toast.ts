import { create } from 'zustand';

export type ToastInput = {
  message: string;
  actionLabel?: string;
  onAction?: () => void;
  durationMs?: number;
};

export type ActiveToast = ToastInput & { id: number };

type ToastState = {
  current: ActiveToast | null;
  showToast: (input: ToastInput) => void;
  hideToast: () => void;
};

let nextId = 0;

/** 토스트 상태(2.7). `components/ui/Toast.tsx` 하나가 이 스토어를 읽어 화면에 그린다. */
export const useToastStore = create<ToastState>((set) => ({
  current: null,
  showToast: (input) => set({ current: { ...input, id: ++nextId } }),
  hideToast: () => set({ current: null }),
}));
