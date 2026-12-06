import { Platform } from 'react-native';

/** ＋ 시트 타일 종류(18번 §2.5). 'EVENT'는 유형이 아니라 이벤트 만들기 타일이지만, "마지막으로 쓴 항목" 기억 대상에 포함한다. */
export type QuickAddKind = 'EXPENSE' | 'SCHEDULE' | 'DIARY' | 'EVENT';

const KEY = 'familyos.lastQuickAdd';

/** 네이티브는 패키지 추가 없이 메모리로만 대체한다(18번 §2.5 — AsyncStorage 금지, 앱 재시작 시 초기화됨). */
let memoryValue: QuickAddKind | null = null;

function isQuickAddKind(v: unknown): v is QuickAddKind {
  return v === 'EXPENSE' || v === 'SCHEDULE' || v === 'DIARY' || v === 'EVENT';
}

/** 마지막으로 쓴 ＋ 타일 — 홈 등 기본 위치에서 맨 앞 타일로 쓴다. */
export function getLastQuickAdd(): QuickAddKind | null {
  if (Platform.OS === 'web') {
    try {
      const raw = typeof localStorage !== 'undefined' ? localStorage.getItem(KEY) : null;
      return isQuickAddKind(raw) ? raw : null;
    } catch {
      return null;
    }
  }
  return memoryValue;
}

export function setLastQuickAdd(kind: QuickAddKind): void {
  if (Platform.OS === 'web') {
    try {
      if (typeof localStorage !== 'undefined') localStorage.setItem(KEY, kind);
    } catch {
      // 스토리지를 쓸 수 없으면(사생활 보호 모드 등) 조용히 무시한다 — 기능은 아니고 편의 기억일 뿐.
    }
    return;
  }
  memoryValue = kind;
}
