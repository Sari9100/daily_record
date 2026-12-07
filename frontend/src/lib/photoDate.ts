import { format, parseISO } from 'date-fns';

/** 사진 촬영일 표시(기기 시간대). 값이 없으면 "촬영일 없음". */
export function formatTakenAt(takenAt: string | null): string {
  if (!takenAt) return '촬영일 없음';
  return format(parseISO(takenAt), 'yyyy.MM.dd');
}

/** 썸네일 캡션용 짧은 표기. 값이 없으면 "-". */
export function formatTakenAtShort(takenAt: string | null): string {
  if (!takenAt) return '-';
  return format(parseISO(takenAt), 'yy.MM.dd');
}
