import { useEffect, useMemo, useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { addMonths, endOfMonth, format, isToday, isYesterday, parse, parseISO, startOfMonth, subMonths } from 'date-fns';
import { ko } from 'date-fns/locale';

import {
  AppHeader,
  BottomSheetModal,
  Card,
  Chip,
  ComboBox,
  EmptyState,
  ErrorState,
  ListRow,
  SearchSheet,
  SegmentedControl,
  SortOrderToggle,
  ViewModeToggle,
  type SearchResultItem,
  type SegmentOption,
} from '@/components/ui';
import { MonthGrid } from '@/components/calendar/MonthGrid';
import { AccountsView } from '@/components/ledger/AccountsView';
import { StatisticsView } from '@/components/ledger/StatisticsView';
import { TransactionDetailBody } from '@/components/ledger/TransactionDetailBody';
import { TxRow } from '@/components/ledger/TxRow';
import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useViewMode } from '@/hooks/use-view-mode';
import { useAccounts, useLinkTransactionsToCollection, useStatistics, useTransactions, type TransactionListParams } from '@/api/ledger';
import { useCollections } from '@/api/collection';
import { useFamilyMembers } from '@/api/schedule';
import { useAuthStore } from '@/store/auth';
import { formatWon } from '@/lib/amount';
import type { Transaction } from '@/domain/ledger';

/** "전체/내 거래/내 계좌"는 그대로 view 값, 구성원 선택은 `MEMBER:<personId>` 로 인코딩(화면 로컬 상태용). */
type ViewFilter = 'ALL' | 'WRITTEN_BY_ME' | 'MY_ACCOUNTS' | `MEMBER:${number}`;
type Segment = 'HISTORY' | 'STATS' | 'ACCOUNTS';

const SEGMENT_OPTIONS: SegmentOption<Segment>[] = [
  { value: 'HISTORY', label: '내역' },
  { value: 'STATS', label: '통계' },
  { value: 'ACCOUNTS', label: '계좌' },
];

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

/** 검색 결과 시트의 보조 텍스트(TxRow 와 무관한 별도 표기 — 검색 목록은 D1 행 모양을 쓰지 않는다). */
function searchAmountText(t: Transaction): string {
  const sign = t.transactionType === 'EXPENSE' ? '-' : t.transactionType === 'INCOME' ? '+' : '';
  return `${sign}${formatWon(t.amount ?? 0)}원`;
}

/** 섹션 머리 라벨(D1 §2.2-4) — "오늘" / "어제 · 11월 26일 (목)" / "11월 24일 (화)". */
function dayLabel(dateKey: string): string {
  const d = parse(dateKey, 'yyyy-MM-dd', new Date());
  if (isToday(d)) return '오늘';
  const dated = format(d, 'M월 d일 (E)', { locale: ko });
  return isYesterday(d) ? `어제 · ${dated}` : dated;
}

type DayGroup = { key: string; label: string; daySum: number; data: Transaction[] };

export default function LedgerScreen() {
  const theme = useTheme();
  const router = useRouter();
  const breakpoint = useBreakpoint();
  const isDesktopLike = breakpoint === 'desktop' || breakpoint === 'wide';

  const [segment, setSegment] = useState<Segment>('HISTORY');
  const [viewMode, setViewMode] = useViewMode('ledger');
  const [sortOrder, setSortOrder] = useState<'asc' | 'desc'>('desc');
  const [month, setMonth] = useState(new Date());
  const [selectedDate, setSelectedDate] = useState<string | null>(null);
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [memberPickerOpen, setMemberPickerOpen] = useState(false);
  const [categoryFilter, setCategoryFilter] = useState<{ id: number; name: string } | null>(null);
  /** 데스크톱(G1·G6) 2단 상세 칸 — 내역 세그먼트에서만 쓴다(§2.6). */
  const [selectedId, setSelectedId] = useState<number | null>(null);

  const [selecting, setSelecting] = useState(false);
  const [selectedIds, setSelectedIds] = useState<Set<number>>(new Set());
  const collectionsQ = useCollections();
  const linkMut = useLinkTransactionsToCollection();

  const me = useAuthStore((s) => s.me);
  const familyQ = useFamilyMembers();
  const accountsQ = useAccounts();
  const [viewFilter, setViewFilter] = useState<ViewFilter>('ALL');
  const selectedMemberName =
    viewFilter.startsWith('MEMBER:')
      ? familyQ.data?.find((m) => m.personId === Number(viewFilter.slice('MEMBER:'.length)))?.name ?? null
      : null;

  const searchResultsQ = useTransactions({ q: searchQuery, page: 0, size: 50 });
  const searchResults: SearchResultItem[] = useMemo(
    () =>
      (searchQuery.length === 0 ? [] : (searchResultsQ.data?.content ?? [])).map((t) => ({
        id: String(t.id),
        title: t.category?.name ?? t.memo ?? '(미분류)',
        subtitle: searchAmountText(t),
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
      categoryId: categoryFilter?.id,
      ...viewFilterToParams(viewFilter),
    }),
    [month, viewFilter, categoryFilter],
  );
  const { data, isLoading, isError, error, refetch, isRefetching } = useTransactions(params);
  const transactions = data?.content ?? [];

  const monthStatsQ = useStatistics(useMemo(() => ({ from: startOfMonth(month).toISOString(), to: endOfMonth(month).toISOString() }), [month]));

  // 월·보기 칩·카테고리 필터가 바뀌어 선택한 거래가 목록에서 사라지면 선택을 해제한다(§2.6).
  useEffect(() => {
    if (selectedId != null && !transactions.some((t) => t.id === selectedId)) {
      setSelectedId(null);
    }
  }, [transactions, selectedId]);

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

  // 날짜별 묶음(D1 §2.2-4). 일 합계는 그날 EXPENSE만(마스킹·수입·이체 제외, X6).
  const dayGroups: DayGroup[] = useMemo(() => {
    const byKey = new Map<string, Transaction[]>();
    for (const t of visibleTransactions) {
      const key = format(parseISO(t.occurredAt), 'yyyy-MM-dd');
      (byKey.get(key) ?? byKey.set(key, []).get(key)!).push(t);
    }
    const keys = [...byKey.keys()].sort((a, b) => (sortOrder === 'asc' ? a.localeCompare(b) : b.localeCompare(a)));
    return keys.map((key) => {
      const data = [...(byKey.get(key) ?? [])].sort((a, b) =>
        sortOrder === 'asc' ? a.occurredAt.localeCompare(b.occurredAt) : b.occurredAt.localeCompare(a.occurredAt),
      );
      const daySum = data.reduce((sum, t) => (!t.masked && t.transactionType === 'EXPENSE' ? sum + (t.amount ?? 0) : sum), 0);
      return { key, label: dayLabel(key), daySum, data };
    });
  }, [visibleTransactions, sortOrder]);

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
    if (isDesktopLike) {
      setSelectedId(t.id);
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

  const changeMonth = (m: Date) => {
    setMonth(m);
    setSelectedDate(null);
  };

  const segmentedControl = (
    <View style={isDesktopLike ? { width: breakpoint === 'wide' ? 240 : 220 } : styles.segRowMobile}>
      <SegmentedControl options={SEGMENT_OPTIONS} value={segment} onChange={setSegment} />
    </View>
  );

  const monthRow = segment !== 'ACCOUNTS' && (
    <View style={styles.monthRow}>
      <View style={styles.monthCenter}>
        <Pressable hitSlop={8} onPress={() => changeMonth(subMonths(month, 1))}>
          <Ionicons name="chevron-back" size={22} color={theme.text} />
        </Pressable>
        <Text style={[styles.monthLabel, { color: theme.text }]}>
          {isDesktopLike ? format(month, 'yyyy년 M월') : format(month, 'M월')}
        </Text>
        <Pressable hitSlop={8} onPress={() => changeMonth(addMonths(month, 1))}>
          <Ionicons name="chevron-forward" size={22} color={theme.text} />
        </Pressable>
      </View>
      {segment === 'HISTORY' && (
        <View style={styles.monthRight}>
          {viewMode === 'INLINE' && <SortOrderToggle order={sortOrder} onChange={setSortOrder} />}
          <ViewModeToggle mode={viewMode} onChange={setViewMode} />
          <Pressable hitSlop={8} onPress={toggleSelecting} accessibilityLabel={selecting ? '선택 취소' : '선택'}>
            <Ionicons name={selecting ? 'checkbox' : 'checkbox-outline'} size={22} color={selecting ? theme.primaryInk : theme.text} />
          </Pressable>
        </View>
      )}
    </View>
  );

  const historyBody = (
    <>
      <View style={styles.cardsRow}>
        <Card style={styles.statCard}>
          <Text style={[styles.h3, { color: theme.textSecondary }]}>지출</Text>
          <Text style={[styles.stat, { color: theme.text }]}>{formatWon(monthStatsQ.data?.totalExpense ?? 0)}</Text>
        </Card>
        <Card style={styles.statCard}>
          <Text style={[styles.h3, { color: theme.textSecondary }]}>수입</Text>
          <Text style={[styles.stat, { color: theme.primaryInk }]}>{formatWon(monthStatsQ.data?.totalIncome ?? 0)}</Text>
        </Card>
      </View>

      <View style={styles.chipRow}>
        <Chip label="전체" selected={viewFilter === 'ALL'} onPress={() => setViewFilter('ALL')} />
        <Chip label="내 거래" selected={viewFilter === 'WRITTEN_BY_ME'} onPress={() => setViewFilter('WRITTEN_BY_ME')} />
        <Chip label="내 계좌" selected={viewFilter === 'MY_ACCOUNTS'} onPress={() => setViewFilter('MY_ACCOUNTS')} />
        {me?.role === 'PARENT' && (
          <Chip
            label={selectedMemberName ? `${selectedMemberName} ▾` : '구성원 ▾'}
            selected={selectedMemberName != null}
            onPress={() => setMemberPickerOpen(true)}
          />
        )}
        {categoryFilter && (
          <Chip label={`${categoryFilter.name} ✕`} selected onPress={() => setCategoryFilter(null)} />
        )}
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
          data={dayGroups}
          keyExtractor={(g) => g.key}
          renderItem={({ item: group }) => (
            <View style={styles.dayBlock}>
              <View style={styles.dayHead}>
                <Text style={[styles.dayLabel, { color: theme.textSecondary }]}>{group.label}</Text>
                <Text style={[styles.dayLabel, { color: theme.textSecondary }]}>
                  {group.daySum !== 0 ? `-${formatWon(group.daySum)}` : ''}
                </Text>
              </View>
              <View style={[styles.group, { backgroundColor: theme.surface, borderColor: theme.ring }]}>
                {group.data.map((t, i) => (
                  <View key={t.id}>
                    {i > 0 && <View style={[styles.rowSep, { backgroundColor: theme.grid }]} />}
                    <TxRow
                      t={t}
                      accounts={accountsQ.data ?? []}
                      onPress={() => openItem(t)}
                      selecting={selecting}
                      checked={selectedIds.has(t.id)}
                      selected={isDesktopLike && selectedId === t.id}
                      myPersonId={me?.personId}
                      members={familyQ.data}
                    />
                  </View>
                ))}
              </View>
            </View>
          )}
          contentContainerStyle={[
            dayGroups.length === 0 ? styles.emptyBox : styles.list,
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
    </>
  );

  const segmentBody =
    segment === 'HISTORY' ? historyBody : segment === 'STATS' ? (
      <ScrollView contentContainerStyle={styles.statsScroll}>
        <StatisticsView
          month={month}
          onSelectCategory={(categoryId, name) => {
            setCategoryFilter({ id: categoryId, name });
            setSegment('HISTORY');
          }}
        />
      </ScrollView>
    ) : (
      <AccountsView />
    );

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['top']}>
      {isDesktopLike ? (
        <View style={styles.desktopHeaderRow}>
          <Text style={[styles.desktopTitle, { color: theme.text }]}>가계부</Text>
          {segmentedControl}
          <Pressable onPress={() => setSearchOpen(true)} hitSlop={8} accessibilityLabel="검색" style={styles.desktopIconBtn}>
            <Ionicons name="search" size={20} color={theme.text} />
          </Pressable>
        </View>
      ) : (
        <>
          <AppHeader title="가계부" onSearch={() => setSearchOpen(true)} />
          <View style={styles.segBox}>{segmentedControl}</View>
        </>
      )}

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

      <BottomSheetModal visible={memberPickerOpen} onClose={() => setMemberPickerOpen(false)} title="구성원 선택">
        {(familyQ.data ?? [])
          .filter((m) => m.personId !== me?.personId)
          .map((m) => (
            <ListRow
              key={m.personId}
              title={m.name}
              onPress={() => {
                setViewFilter(`MEMBER:${m.personId}`);
                setMemberPickerOpen(false);
              }}
            />
          ))}
      </BottomSheetModal>

      {monthRow}

      {isDesktopLike && segment === 'HISTORY' ? (
        <View style={styles.desktopSplit}>
          <View style={styles.desktopListPane}>{segmentBody}</View>
          <View
            style={[
              styles.desktopDetailPane,
              { width: breakpoint === 'wide' ? 400 : 340, backgroundColor: theme.surface, borderLeftColor: theme.grid },
            ]}>
            <View style={[styles.desktopDetailHead, { borderBottomColor: theme.grid }]}>
              <Text style={[styles.desktopDetailTitle, { color: theme.text }]}>거래</Text>
              {selectedId != null && (
                <Pressable hitSlop={8} onPress={() => setSelectedId(null)} accessibilityLabel="선택 해제">
                  <Ionicons name="close" size={20} color={theme.text} />
                </Pressable>
              )}
            </View>
            <View style={styles.desktopDetailBody}>
              {selectedId != null ? (
                <TransactionDetailBody key={selectedId} id={selectedId} onClose={() => setSelectedId(null)} keepOpenOnSave />
              ) : (
                <View style={styles.center}>
                  <EmptyState text="거래를 고르면 여기에 보여요." />
                </View>
              )}
            </View>
          </View>
        </View>
      ) : (
        <View style={styles.flex}>{segmentBody}</View>
      )}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  flex: { flex: 1 },
  segBox: { paddingHorizontal: Spacing.three, paddingBottom: Spacing.two },
  segRowMobile: { width: '100%' },
  desktopHeaderRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: Spacing.three,
    paddingTop: 4,
    paddingHorizontal: 20,
    paddingBottom: 8,
  },
  desktopTitle: { fontSize: 22, fontWeight: '700' },
  desktopIconBtn: { width: 44, height: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center' },
  monthRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two,
  },
  monthCenter: { flexDirection: 'row', alignItems: 'center', gap: Spacing.two },
  monthLabel: { fontSize: 17, fontWeight: '700' },
  monthRight: { flexDirection: 'row', alignItems: 'center', gap: Spacing.three },
  cardsRow: { flexDirection: 'row', gap: 10, paddingHorizontal: Spacing.three },
  statCard: { flex: 1, marginTop: 0 },
  h3: { fontSize: 14, fontWeight: '600', marginBottom: 8 },
  stat: { fontSize: 26, fontWeight: '700', letterSpacing: -0.02 },
  chipRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, paddingHorizontal: Spacing.three, paddingTop: Spacing.three },
  calendarBox: { paddingHorizontal: Spacing.two, paddingTop: Spacing.two },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: Spacing.four },
  list: { paddingHorizontal: Spacing.three, paddingTop: Spacing.three, paddingBottom: 96 },
  listWithActionBar: { paddingBottom: 96 },
  emptyBox: { flexGrow: 1 },
  dayBlock: { marginBottom: 4 },
  dayHead: { flexDirection: 'row', justifyContent: 'space-between', marginTop: 16, marginBottom: 6, paddingHorizontal: 2 },
  dayLabel: { fontSize: 13, fontWeight: '600' },
  group: { borderWidth: 1, borderRadius: 16, paddingHorizontal: 14 },
  rowSep: { height: 1 },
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
  desktopSplit: { flex: 1, flexDirection: 'row' },
  desktopListPane: { flex: 1, paddingTop: 2 },
  desktopDetailPane: { borderLeftWidth: 1 },
  desktopDetailHead: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.three,
    borderBottomWidth: 1,
  },
  desktopDetailTitle: { fontSize: 18, fontWeight: '700' },
  desktopDetailBody: { flex: 1 },
  statsScroll: { paddingBottom: Spacing.four },
});
