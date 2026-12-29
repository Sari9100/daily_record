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

/** [architecture/55 P5·P6] 캡션을 탭해 `DateInput`으로 바꿀 때 쓸 초기값("YYYY-MM-DD"). 촬영일이
 * 없으면 fallback(보통 일기 recordedOn)을 쓴다 — "촬영일 없음"도 탭해서 바로 날짜를 넣을 수 있도록. */
export function takenAtToDateInputValue(takenAt: string | null, fallback: string): string {
  return takenAt ? format(parseISO(takenAt), 'yyyy-MM-dd') : fallback;
}
