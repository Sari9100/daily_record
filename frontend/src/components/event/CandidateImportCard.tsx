import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { ActivityIndicator, Image, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { differenceInCalendarDays, parseISO } from 'date-fns';

import { Badge, Card } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useCollectionCandidates } from '@/api/collection';
import { mediaUrl } from '@/domain/config';
import { formatWon } from '@/lib/amount';

const MAX_DAYS = 92;
const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

export type CandidateSelection = {
  transactionIds: number[];
  diaryIds: number[];
  photoIds: number[];
  /** 체크된 묶음의 건수 합(= 연결될 id 수 합) — 버튼 문구 "만들고 N개 가져오기"에 쓴다. */
  count: number;
};

const EMPTY_SELECTION: CandidateSelection = { transactionIds: [], diaryIds: [], photoIds: [], count: 0 };

type Checked = { tx: boolean; diary: boolean; photo: boolean };

function CheckRow({ checked, onToggle, children }: { checked: boolean; onToggle: () => void; children: ReactNode }) {
  const theme = useTheme();
  return (
    <Pressable style={styles.checkRow} onPress={onToggle} hitSlop={6}>
      <Ionicons
        name={checked ? 'checkmark-circle' : 'ellipse-outline'}
        size={20}
        color={checked ? theme.primaryInk : theme.textMuted}
      />
      <View style={styles.checkRowBody}>{children}</View>
    </Pressable>
  );
}

/**
 * 가져오기 후보 카드(X12·X13, §2.1). 이벤트 만들기 폼(§2.4)과 "기록 가져오기" 시트(§2.5)가 같이 쓴다.
 * `from`/`to` 는 로컬 날짜(YYYY-MM-DD). `from` 이 없으면(아직 기간을 안 정함) 아무것도 그리지 않는다.
 */
export function CandidateImportCard({
  from,
  to,
  onSelectionChange,
}: {
  from: string | null;
  to: string | null;
  onSelectionChange: (sel: CandidateSelection) => void;
}) {
  const theme = useTheme();
  const [checked, setChecked] = useState<Checked>({ tx: true, diary: true, photo: true });

  const effectiveTo = to || from;
  // [problems/27 N1] 네이티브 직접 입력 중 미완성 날짜 문자열(예 "2026-1")이면 조회하지 않는다.
  const validDates = !!from && !!effectiveTo && DATE_RE.test(from) && DATE_RE.test(effectiveTo);
  const overLimit = validDates && differenceInCalendarDays(parseISO(effectiveTo as string), parseISO(from as string)) + 1 > MAX_DAYS;
  const enabled = validDates && !overLimit;

  const candidatesQ = useCollectionCandidates(from, effectiveTo, enabled);
  const data = candidatesQ.data;

  useEffect(() => {
    setChecked({ tx: true, diary: true, photo: true });
  }, [from, effectiveTo]);

  const selection = useMemo<CandidateSelection>(() => {
    if (!data) return EMPTY_SELECTION;
    const transactionIds = checked.tx ? data.transactions.map((t) => t.id) : [];
    const diaryIds = checked.diary ? data.diaries.map((d) => d.id) : [];
    const photoIds = checked.photo ? data.photos.map((p) => p.id) : [];
    return {
      transactionIds,
      diaryIds,
      photoIds,
      count: transactionIds.length + diaryIds.length + photoIds.length,
    };
  }, [data, checked]);

  useEffect(() => {
    onSelectionChange(selection);
  }, [selection]);

  if (!from) return null;

  if (overLimit) {
    return (
      <Card>
        <Text style={{ color: theme.textSecondary, fontSize: 14 }}>가져오기는 92일까지만 할 수 있어요.</Text>
      </Card>
    );
  }

  if (candidatesQ.isLoading) {
    return (
      <Card>
        <ActivityIndicator />
      </Card>
    );
  }

  if (!data) return null;

  const total = data.totals.transactionCount + data.totals.diaryCount + data.totals.photoCount;
  if (total === 0) {
    return (
      <Card>
        <Text style={{ color: theme.textSecondary, fontSize: 14 }}>이 기간에 가져올 기록이 없어요.</Text>
      </Card>
    );
  }

  const capped =
    data.transactions.length < data.totals.transactionCount ||
    data.diaries.length < data.totals.diaryCount ||
    data.photos.length < data.totals.photoCount;

  return (
    <Card>
      <View style={styles.header}>
        <Text style={[styles.headerTitle, { color: theme.text }]}>이미 있는 기록 가져오기</Text>
        <Badge label={`${total}개`} variant="accent" />
      </View>
      <Text style={[styles.subtitle, { color: theme.textSecondary }]}>이 기간에 이벤트와 연결되지 않은 항목이에요.</Text>

      {data.totals.transactionCount > 0 && (
        <CheckRow checked={checked.tx} onToggle={() => setChecked((p) => ({ ...p, tx: !p.tx }))}>
          <Text style={[styles.rowLabel, { color: theme.text }]}>거래 {data.totals.transactionCount}건</Text>
          {data.totals.transactionExpense > 0 && (
            <Text style={[styles.rowHint, { color: theme.textSecondary }]}>-{formatWon(data.totals.transactionExpense)}원</Text>
          )}
        </CheckRow>
      )}

      {data.totals.photoCount > 0 && (
        <CheckRow checked={checked.photo} onToggle={() => setChecked((p) => ({ ...p, photo: !p.photo }))}>
          <Text style={[styles.rowLabel, { color: theme.text }]}>사진 {data.totals.photoCount}장</Text>
          <View style={styles.photoStrip}>
            {data.photos.slice(0, 6).map((p) => (
              <Image key={p.id} source={{ uri: mediaUrl(p.thumbnailUrl) }} style={[styles.thumb, { backgroundColor: theme.grid }]} resizeMode="cover" />
            ))}
          </View>
        </CheckRow>
      )}

      {data.totals.diaryCount > 0 && (
        <CheckRow checked={checked.diary} onToggle={() => setChecked((p) => ({ ...p, diary: !p.diary }))}>
          <Text style={[styles.rowLabel, { color: theme.text }]}>기록 {data.totals.diaryCount}건</Text>
          {data.diaries[0]?.title && (
            <Text style={[styles.rowHint, { color: theme.textSecondary }]} numberOfLines={1}>
              &quot;{data.diaries[0].title}&quot;
            </Text>
          )}
        </CheckRow>
      )}

      {capped && <Text style={[styles.cappedNote, { color: theme.textMuted }]}>최근 500개만 가져와요</Text>}
    </Card>
  );
}

const styles = StyleSheet.create({
  header: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  headerTitle: { fontSize: 16, fontWeight: '700' },
  subtitle: { fontSize: 12, marginTop: 4 },
  checkRow: { flexDirection: 'row', alignItems: 'flex-start', gap: 10, marginTop: Spacing.three },
  checkRowBody: { flex: 1, gap: 4 },
  rowLabel: { fontSize: 14, fontWeight: '600' },
  rowHint: { fontSize: 12 },
  photoStrip: { flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginTop: 2 },
  thumb: { width: 40, height: 40, borderRadius: 8 },
  cappedNote: { fontSize: 11, marginTop: Spacing.two },
});
