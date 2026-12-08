import { useMemo, useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { endOfMonth, format, parseISO, startOfMonth } from 'date-fns';

import {
  AppHeader,
  ComboBox,
  EmptyState,
  ErrorState,
  SearchSheet,
  SortOrderToggle,
  ViewModeToggle,
  type SearchResultItem,
} from '@/components/ui';
import { ChipGroup, type ChipOption } from '@/components/ChipGroup';
import { MonthGrid } from '@/components/calendar/MonthGrid';
import { MonthNav } from '@/components/calendar/MonthNav';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useViewMode } from '@/hooks/use-view-mode';
import { useLinkTransactionsToCollection, useTransactions, type TransactionListParams } from '@/api/ledger';
import { useCollections } from '@/api/collection';
import { useFamilyMembers } from '@/api/schedule';
import { useAuthStore } from '@/store/auth';
import type { FamilyMember } from '@/domain/schedule';
import type { Transaction } from '@/domain/ledger';

/** "전체/내 거래/내 계좌"는 그대로 view 값, 구성원 칩은 `MEMBER:<personId>` 로 인코딩(화면 로컬 상태용). */
type ViewFilter = 'ALL' | 'WRITTEN_BY_ME' | 'MY_ACCOUNTS' | `MEMBER:${number}`;

function viewFilterToParams(filter: ViewFilter): Pick<TransactionListParams, 'view' | 'memberId'> {
  if (filter === 'ALL' || filter === 'WRITTEN_BY_ME' || filter === 'MY_ACCOUNTS') {
    return { view: filter };
  }
  return { view: 'MEMBER', memberId: Number(filter.slice('MEMBER:'.length)) };
}

function amountColor(type: Transaction['transactionType'], theme: ReturnType<typeof useTheme>): string {
  if (type === 'EXPENSE') return theme.danger;
  if (type === 'INCOME') return theme.success;
  return theme.textSecondary;
}

function amountText(t: Transaction): string {
  // 마스킹 행(t.masked)은 이 함수를 타지 않는다(Row가 먼저 분기) — amount null 가드는 타입만 맞춘다.
  const sign = t.transactionType === 'EXPENSE' ? '-' : t.transactionType === 'INCOME' ? '+' : '';
  return `${sign}${Math.round(t.amount ?? 0).toLocaleString('ko-KR')}원`;
}

/** 유형별 노출 계좌. 마스킹(null)은 "비공개"(빈칸 금지, frontend/CLAUDE.md §2). */
function accountText(t: Transaction): string {
  const mask = '비공개';
  if (t.transactionType === 'EXPENSE') return t.sourceAccount?.name ?? mask;
  if (t.transactionType === 'INCOME') return t.targetAccount?.name ?? mask;
  return `${t.sourceAccount?.name ?? mask} → ${t.targetAccount?.name ?? mask}`;
}

/** `createdBy !== 나` 이면 "○○이 씀"을 덧붙인다(색 아바타는 UX-1에서). */
function writerSuffix(t: Transaction, myPersonId: number | undefined, members: FamilyMember[] | undefined): string {
  if (t.createdBy == null || t.createdBy === myPersonId) return '';
  const name = members?.find((m) => m.personId === t.createdBy)?.name;
  return name ? ` · ${name}이 씀` : '';
}

function Row({
  t,
  onPress,
  selecting,
  selected,
  myPersonId,
  members,
}: {
  t: Transaction;
  onPress: () => void;
  selecting: boolean;
  selected: boolean;
  myPersonId: number | undefined;
  members: FamilyMember[] | undefined;
}) {
  const theme = useTheme();

  // [S3, architecture/25 §4.4] 마스킹 행 — 날짜만 있고 금액·내용은 없다. 누를 수도 선택할 수도 없다.
  if (t.masked) {
    const dateLabel = format(parseISO(t.occurredAt), 'M/d HH:mm');
    return (
      <View style={styles.row} accessibilityLabel={`비공개 거래, ${dateLabel}`}>
        <Ionicons name="lock-closed-outline" size={18} color={theme.textMuted} />
        <View style={styles.rowLeft}>
          <Text style={[styles.rowTitle, { color: theme.textSecondary }]}>비공개</Text>
        </View>
        <View style={styles.rowRight}>
          <Text style={[styles.amount, { color: theme.textMuted }]}>•••</Text>
          <Text style={[styles.time, { color: theme.textMuted }]}>{dateLabel}</Text>
        </View>
      </View>
    );
  }

  const title = t.category?.name ?? t.memo ?? '(미분류)';
  return (
    <Pressable style={styles.row} onPress={onPress}>
      {selecting && (
        <Ionicons
          name={selected ? 'checkbox' : 'square-outline'}
          size={22}
          color={selected ? theme.primaryInk : theme.textMuted}
        />
      )}
      <View style={styles.rowLeft}>
        <Text style={[styles.rowTitle, { color: theme.text }]} numberOfLines={1}>
          {title}
        </Text>
        <Text style={[styles.rowSub, { color: theme.textSecondary }]} numberOfLines={1}>
          {accountText(t)}
          {t.memo && t.category ? ` · ${t.memo}` : ''}
          {writerSuffix(t, myPersonId, members)}
        </Text>
      </View>
      <View style={styles.rowRight}>
        <Text style={[styles.amount, { color: amountColor(t.transactionType, theme) }]}>{amountText(t)}</Text>
        <Text style={[styles.time, { color: theme.textMuted }]}>{format(parseISO(t.occurredAt), 'M/d HH:mm')}</Text>
      </View>
    </Pressable>
  );
}

export default function LedgerScreen() {
  const theme = useTheme();
  const router = useRouter();
  const [viewMode, setViewMode] = useViewMode('ledger');
  const [sortOrder, setSortOrder] = useState<'asc' | 'desc'>('desc');
  const [month, setMonth] = useState(new Date());
  const [selectedDate, setSelectedDate] = useState<string | null>(null);
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');

  const [selecting, setSelecting] = useState(false);
  const [selectedIds, setSelectedIds] = useState<Set<number>>(new Set());
  const collectionsQ = useCollections();
  const linkMut = useLinkTransactionsToCollection();

  const me = useAuthStore((s) => s.me);
  const familyQ = useFamilyMembers();
  const [viewFilter, setViewFilter] = useState<ViewFilter>('ALL');
  const viewOptions: ChipOption<ViewFilter>[] = useMemo(() => {
    const base: ChipOption<ViewFilter>[] = [
      { value: 'ALL', label: '전체' },
      { value: 'WRITTEN_BY_ME', label: '내 거래' },
      { value: 'MY_ACCOUNTS', label: '내 계좌' },
    ];
    if (me?.role !== 'PARENT') return base;
    // 부모는 다른 부모·자녀 구성원 모두를 memberId 로 조회할 수 있다(서버 parseView 기준, 11번 §3 자녀 공개 설정 적용은 서버가 처리).
    const memberChips = (familyQ.data ?? [])
      .filter((m) => m.personId !== me.personId)
      .map((m) => ({ value: `MEMBER:${m.personId}` as ViewFilter, label: m.name }));
    return [...base, ...memberChips];
  }, [me, familyQ.data]);

  const searchResultsQ = useTransactions({ q: searchQuery, page: 0, size: 50 });
  const searchResults: SearchResultItem[] = useMemo(
    () =>
      (searchQuery.length === 0 ? [] : (searchResultsQ.data?.content ?? [])).map((t) => ({
        id: String(t.id),
        title: t.category?.name ?? t.memo ?? '(미분류)',
        subtitle: amountText(t),
        date: format(parseISO(t.occurredAt), 'yyyy-MM-dd'),
      })),
    [searchQuery, searchResultsQ.data],
  );

  const params = useMemo(
    () => ({
      from: startOfMonth(month).toISOString(),
      to: endOfMonth(month).toISOString(),
      page: 0,
      size: 200,
      ...viewFilterToParams(viewFilter),
    }),
    [month, viewFilter],
  );
  const { data, isLoading, isError, error, refetch, isRefetching } = useTransactions(params);
  const transactions = data?.content ?? [];

  const markersByDate = useMemo(() => {
    const map: Record<string, { color: string }[]> = {};
    for (const t of transactions) {
      const key = format(parseISO(t.occurredAt), 'yyyy-MM-dd');
      const color = amountColor(t.transactionType, theme);
      (map[key] ??= []).push({ color });
    }
    return map;
  }, [transactions, theme]);

  const visibleTransactions = useMemo(() => {
    const base =
      viewMode === 'CALENDAR' && selectedDate
        ? transactions.filter((t) => format(parseISO(t.occurredAt), 'yyyy-MM-dd') === selectedDate)
        : transactions;
    if (viewMode !== 'INLINE') return base;
    return [...base].sort((a, b) =>
      sortOrder === 'asc' ? a.occurredAt.localeCompare(b.occurredAt) : b.occurredAt.localeCompare(a.occurredAt),
    );
  }, [transactions, viewMode, selectedDate, sortOrder]);

  const toggleSelecting = () => {
    setSelecting((prev) => !prev);
    setSelectedIds(new Set());
  };

  const toggleSelected = (id: number) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const openItem = (t: Transaction) => {
    if (selecting) {
      toggleSelected(t.id);
      return;
    }
    router.push({ pathname: '/transaction/[id]', params: { id: t.id } });
  };

  const linkSelectedTo = async (collectionId: number | null) => {
    if (collectionId == null) return;
    await linkMut.mutateAsync({ transactionIds: [...selectedIds], collectionId });
    setSelecting(false);
    setSelectedIds(new Set());
  };

  const collectionOptions = (collectionsQ.data ?? []).map((c) => ({
    value: c.id,
    label: c.tags.length > 0 ? `${c.name} (${c.tags.join(', ')})` : c.name,
  }));

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['top']}>
      <AppHeader
        title="가계부"
        onSearch={() => setSearchOpen(true)}
        links={[
          { label: selecting ? '선택 취소' : '선택', onPress: toggleSelecting },
          { label: '통계', onPress: () => router.push('/statistics') },
          { label: '계좌', onPress: () => router.push('/accounts') },
          { label: '카테고리', onPress: () => router.push('/categories') },
        ]}
      />

      <SearchSheet
        visible={searchOpen}
        onClose={() => setSearchOpen(false)}
        onQueryChange={setSearchQuery}
        results={searchResults}
        isLoading={searchResultsQ.isFetching}
        placeholder="메모 검색"
        onSelect={(item) => {
          setMonth(parseISO(item.date));
          setSelectedDate(item.date);
          if (viewMode !== 'CALENDAR') setViewMode('CALENDAR');
          setSearchOpen(false);
        }}
      />

      <MonthNav
        month={month}
        onMonthChange={(m) => {
          setMonth(m);
          setSelectedDate(null);
        }}
        right={
          <>
            {viewMode === 'INLINE' && <SortOrderToggle order={sortOrder} onChange={setSortOrder} />}
            <ViewModeToggle mode={viewMode} onChange={setViewMode} />
          </>
        }
      />

      <View style={styles.viewFilterBox}>
        <ChipGroup options={viewOptions} value={viewFilter} onChange={setViewFilter} />
      </View>

      {viewMode === 'CALENDAR' && (
        <View style={styles.calendarBox}>
          <MonthGrid
            month={month}
            markersByDate={markersByDate}
            selectedDate={selectedDate}
            onSelectDate={(d) => setSelectedDate((prev) => (prev === d ? null : d))}
          />
        </View>
      )}

      {isLoading ? (
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      ) : isError ? (
        <View style={styles.center}>
          <ErrorState
            message={`거래를 불러오지 못했습니다.${error instanceof Error ? `\n${error.message}` : ''}`}
            onRetry={refetch}
          />
        </View>
      ) : (
        <FlatList
          data={visibleTransactions}
          keyExtractor={(t) => String(t.id)}
          renderItem={({ item }) => (
            <Row
              t={item}
              onPress={() => openItem(item)}
              selecting={selecting}
              selected={selectedIds.has(item.id)}
              myPersonId={me?.personId}
              members={familyQ.data}
            />
          )}
          ItemSeparatorComponent={() => <View style={[styles.sep, { backgroundColor: theme.surfaceMuted }]} />}
          contentContainerStyle={[
            visibleTransactions.length === 0 ? styles.emptyBox : styles.list,
            selecting && selectedIds.size > 0 ? styles.listWithActionBar : null,
          ]}
          onRefresh={refetch}
          refreshing={isRefetching}
          ListEmptyComponent={
            <EmptyState
              text={
                viewMode === 'CALENDAR' && selectedDate
                  ? '이 날짜엔 거래가 없어요.'
                  : '아직 거래가 없어요.\n+ 버튼으로 첫 거래를 입력해 보세요.'
              }
            />
          }
        />
      )}

      {selecting && selectedIds.size > 0 && (
        <View style={[styles.actionBar, { backgroundColor: theme.surface, borderTopColor: theme.grid }]}>
          <Text style={[styles.actionBarText, { color: theme.text }]}>{selectedIds.size}개 선택됨</Text>
          <View style={styles.actionBarCombo}>
            <ComboBox
              options={collectionOptions}
              value={null}
              onChange={linkSelectedTo}
              placeholder="이벤트에 연결"
              searchPlaceholder="이벤트 이름·태그 검색"
              emptyText="연결할 수 있는 이벤트가 없어요. 이벤트 탭에서 먼저 만들어보세요."
            />
          </View>
        </View>
      )}
      {linkMut.isError && (
        <Text style={{ color: theme.danger, fontSize: 13, textAlign: 'center', paddingBottom: 8 }}>
          {linkMut.error instanceof Error ? linkMut.error.message : '연결에 실패했습니다.'}
        </Text>
      )}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  viewFilterBox: { paddingHorizontal: Spacing.three, paddingBottom: Spacing.two },
  calendarBox: { paddingHorizontal: Spacing.two, paddingBottom: Spacing.two },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: Spacing.four },
  errorText: { textAlign: 'center', fontSize: 14, lineHeight: 20 },
  list: { paddingHorizontal: Spacing.three, paddingBottom: 96 },
  listWithActionBar: { paddingBottom: 96 },
  emptyBox: { flexGrow: 1 },
  row: { flexDirection: 'row', alignItems: 'center', paddingVertical: 12, gap: 12 },
  rowLeft: { flex: 1, gap: 3 },
  rowTitle: { fontSize: 16, fontWeight: '500' },
  rowSub: { fontSize: 13 },
  rowRight: { alignItems: 'flex-end', gap: 3 },
  amount: { fontSize: 16, fontWeight: '700' },
  time: { fontSize: 12 },
  sep: { height: 1 },
  actionBar: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 0,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two + 4,
    borderTopWidth: 1,
  },
  actionBarText: { fontSize: 15, fontWeight: '600' },
  actionBarCombo: { width: 220 },
});
