import { useState } from 'react';

import { SearchSheet, type SearchResultItem } from '@/components/ui';
import { useDiaries } from '@/api/diary';

/**
 * [architecture/64] "미정리 사진" 화면에서 선택한 사진들을 붙일 기존 일기 하나를 검색해 고른다.
 * `EventPhotoPicker`와 반대 방향(사진 여러 장 → 일기 하나)이라 그리드가 아니라 `SearchSheet` 재사용.
 */
export function DiaryPicker({
  visible,
  onClose,
  onSelect,
}: {
  visible: boolean;
  onClose: () => void;
  onSelect: (diaryId: number) => void;
}) {
  const [q, setQ] = useState('');
  const diariesQ = useDiaries({ q }, { enabled: visible && q.trim().length > 0 });

  const results: SearchResultItem[] = (diariesQ.data ?? []).map((d) => ({
    id: String(d.id),
    title: d.title || '(제목 없음)',
    subtitle: '',
    date: d.recordedOn,
  }));

  return (
    <SearchSheet
      visible={visible}
      onClose={onClose}
      onQueryChange={setQ}
      results={results}
      isLoading={diariesQ.isLoading}
      onSelect={(item) => onSelect(Number(item.id))}
      placeholder="일기 제목 검색"
    />
  );
}
