import { useEffect, useMemo, useRef, useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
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
import { NotificationBell } from '@/components/notification/NotificationBell';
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
import { useSettings } from '@/api/settings';
import { useAuthStore } from '@/store/auth';
import { formatWon } from '@/lib/amount';
import type { StatsBasis, Transaction } from '@/domain/ledger';

/** "전체/내 거래/내 계좌"는 그대로 view 값, 구성원 선택은 `MEMBER:<personId>` 로 인코딩(화면 로컬 상태용).
 * [S4] FAMILY_ACCOUNTS·MEMBER_ACCOUNTS 는 통계 막대 → 내역 이동 전용(§5.2) — 보기 칩 줄에 고정 칩이 없다. */
type ViewFilter =
  | 'ALL'
  | 'WRITTEN_BY_ME'
  | 'MY_ACCOUNTS'
  | 'FAMILY_ACCOUNTS'
  | `MEMBER:${number}`
  | `MEMBER_ACCOUNTS:${number}`;
type Segment = 'HISTORY' | 'STATS' | 'ACCOUNTS';

const SEGMENT_OPTIONS: SegmentOption<Segment>[] = [
  { value: 'HISTORY', label: '내역' },
  { value: 'STATS', label: '통계' },
  { value: 'ACCOUNTS', label: '계좌' },
];

const BASIS_OPTIONS: SegmentOption<StatsBasis>[] = [
  { value: 'ACCOUNT_OWNER', label: '내 계좌 기준' },
  { value: 'ACTOR', label: '내가 쓴 것 기준' },
];

function viewFilterToParams(filter: ViewFilter): Pick<TransactionListParams, 'view' | 'memberId'> {
  if (filter === 'ALL' || filter === 'WRITTEN_BY_ME' || filter === 'MY_ACCOUNTS' || filter === 'FAMILY_ACCOUNTS') {
    return { view: filter };
  }
  if (filter.startsWith('MEMBER_ACCOUNTS:')) {
    return { view: 'MEMBER_ACCOUNTS', memberId: Number(filter.slice('MEMBER_ACCOUNTS:'.length)) };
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

  // [UX-6a §2.3] 홈의 "가족 공용 ›" 링크(`/ledger?seg=stats`)가 [통계] 세그먼트를 바로 연다.
  // `view` 쿼리 → `segment` 동기화와 같은 렌더 중 보정 패턴(`calendar.tsx`).
  const { seg } = useLocalSearchParams<{ seg?: string }>();
  const [segment, setSegment] = useState<Segment>(seg === 'stats' ? 'STATS' : seg === 'accounts' ? 'ACCOUNTS' : 'HISTORY');
  const [syncedSeg, setSyncedSeg] = useState(seg);
  if (seg !== syncedSeg) {
    setSyncedSeg(seg);
    if (seg === 'stats') setSegment('STATS');
    if (seg === 'accounts') setSegment('ACCOUNTS'); // [S5 N19] 알림에서 이동할 때 [계좌] 세그먼트로 바로 연다.
  }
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

  // [S4] 통계 기준 — 처음 값은 설정의 statsDefaultBasis, 도착 전에는 null(카드에 "—"). 이후 토글은 로컬에만 남는다(Y7).
  const [basis, setBasis] = useState<StatsBasis | null>(null);
  const basisSeededRef = useRef(false);
  /** 통계 세그먼트 전용 구성원 선택(부모만) — 내역 보기 칩의 구성원 선택과는 별개다. */
  const [statsMemberId, setStatsMemberId] = useState<number | null>(null);
  const [statsMemberPickerOpen, setStatsMemberPickerOpen] = useState(false);

  const [selecting, setSelecting] = useState(false);
  const [selectedIds, setSelectedIds] = useState<Set<number>>(new Set());
  const collectionsQ = useCollections();
  const linkMut = useLinkTransactionsToCollection();

  const me = useAuthStore((s) => s.me);
  const familyQ = useFamilyMembers();
  const accountsQ = useAccounts();
  const settingsQ = useSettings();
  const [viewFilter, setViewFilter] = useState<ViewFilter>('ALL');
  const selectedMemberName =
    viewFilter.startsWith('MEMBER:')
      ? familyQ.data?.find((m) => m.personId === Number(viewFilter.slice('MEMBER:'.length)))?.name ?? null
      : null;
  const familyAccountsActive = viewFilter === 'FAMILY_ACCOUNTS';
  const memberAccountsName = viewFilter.startsWith('MEMBER_ACCOUNTS:')
    ? familyQ.data?.find((m) => m.personId === Number(viewFilter.slice('MEMBER_ACCOUNTS:'.length)))?.name ?? null
    : null;

  // 설정 도착 시 1회만 기준 기본값으로 seed — 사용자가 이미 토글을 바꿨으면(이후 재조정) 덮어쓰지 않는다(Y7).
  useEffect(() => {
    if (!basisSeededRef.current && settingsQ.data) {
      setBasis(settingsQ.data.statsDefaultBasis);
      basisSeededRef.current = true;
    }
  }, [settingsQ.data]);

  const statsMemberName = statsMemberId == null ? undefined : familyQ.data?.find((m) => m.personId === statsMemberId)?.name;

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

  // [S4] 내역 카드는 항상 "나" 기준 — memberId 는 넣지 않는다. basis 가 아직 없으면(설정 도착 전) 카드에 "—"만 보인다.
  const monthStatsQ = useStatistics(
    useMemo(
      () => ({ from: startOfMonth(month).toISOString(), to: endOfMonth(month).toISOString(), basis: basis ?? undefined }),
      [month, basis],
    ),
  );
  const familyAccountSpending = monthStatsQ.data?.familyAccountSpending ?? 0;
  const spentByOthers = monthStatsQ.data?.spentByOthers ?? 0;
  const showThirdCard = isDesktopLike && basis === 'ACCOUNT_OWNER' && spentByOthers > 0;
  const leadSentence = showThirdCard ? '지출·다른 사람 사용은 내 계좌 기준이에요.' : null;
  const familySentence =
    basis === 'ACCOUNT_OWNER' && familyAccountSpending > 0
      ? showThirdCard
        ? `가족 공용 계좌 지출 ${formatWon(familyAccountSpending)}원은 합계에 넣지 않았어요 ›`
        : `가족 공용 계좌 지출 ${formatWon(familyAccountSpending)}원은 위 합계에 넣지 않았어요 ›`
      : null;
  const cardNoteLine = [leadSentence, familySentence].filter(Boolean).join(' ');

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
      {segment === 'STATS' && me?.role === 'PARENT' && (
        <View style={styles.monthRight}>
          <Chip
            label={statsMemberId == null ? '구성원: 나 ▾' : `구성원: ${statsMemberName ?? '구성원'} ▾`}
            selected={statsMemberId != null}
            onPress={() => setStatsMemberPickerOpen(true)}
          />
        </View>
      )}
    </View>
  );

  const basisRow = segment === 'STATS' && basis !== null && (
    <View style={styles.basisRow}>
      <SegmentedControl options={BASIS_OPTIONS} value={basis} onChange={setBasis} />
    </View>
  );

  const historyBody = (
    <>
      <View style={styles.cardsRow}>
        <Card style={styles.statCard}>
          <Text style={[styles.h3, { color: theme.textSecondary }]}>
            {basis === null ? '지출' : basis === 'ACCOUNT_OWNER' ? '지출 · 내 계좌 기준' : '지출 · 내가 쓴 것'}
          </Text>
          <Text style={[styles.stat, { color: theme.text }]}>
            {basis === null ? '—' : formatWon(monthStatsQ.data?.totalExpense ?? 0)}
          </Text>
        </Card>
        <Card style={styles.statCard}>
          <Text style={[styles.h3, { color: theme.textSecondary }]}>수입</Text>
          <Text style={[styles.stat, { color: theme.primaryInk }]}>
            {basis === null ? '—' : formatWon(monthStatsQ.data?.totalIncome ?? 0)}
          </Text>
        </Card>
        {showThirdCard && (
          <Card style={styles.statCard}>
            <Text style={[styles.h3, { color: theme.textSecondary }]}>다른 사람 사용 (내 계좌)</Text>
            <Text style={[styles.stat, { color: theme.text }]}>{formatWon(spentByOthers)}</Text>
          </Card>
        )}
      </View>

      {cardNoteLine !== '' &&
        (familySentence ? (
          <Pressable onPress={() => setViewFilter('FAMILY_ACCOUNTS')}>
            <Text style={[styles.cardNote, { color: theme.textSecondary }]}>{cardNoteLine}</Text>
          </Pressable>
        ) : (
          <Text style={[styles.cardNote, { color: theme.textSecondary }]}>{cardNoteLine}</Text>
        ))}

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
        {familyAccountsActive && <Chip label="가족 공용 ✕" selected onPress={() => setViewFilter('ALL')} />}
        {memberAccountsName && <Chip label={`${memberAccountsName} 계좌 ✕`} selected onPress={() => setViewFilter('ALL')} />}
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
        {basis === null ? (
          <View style={styles.center}>
            <ActivityIndicator />
          </View>
        ) : (
          <StatisticsView
            month={month}
            basis={basis}
            memberId={statsMemberId}
            memberName={statsMemberName}
            onSelectCategory={(categoryId, name) => {
              setCategoryFilter({ id: categoryId, name });
              // [S4 §5.2] 막대 → 내역 이동 매핑: 나/구성원 × 기준(ACCOUNT_OWNER/ACTOR).
              if (statsMemberId == null) {
                setViewFilter(basis === 'ACCOUNT_OWNER' ? 'MY_ACCOUNTS' : 'WRITTEN_BY_ME');
              } else {
                setViewFilter(
                  basis === 'ACCOUNT_OWNER' ? `MEMBER_ACCOUNTS:${statsMemberId}` : `MEMBER:${statsMemberId}`,
                );
              }
              setSegment('HISTORY');
            }}
          />
        )}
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
          {/* [S6 H15] 변경 내역 진입점 — 전용 메뉴 대신 아이콘 하나(항목이 1개뿐이라 메뉴는 과함). */}
          <Pressable
            onPress={() => router.push('/ledger-history' as never)}
            hitSlop={8}
            accessibilityLabel="변경 내역"
            style={styles.desktopIconBtn}>
            <Ionicons name="time-outline" size={20} color={theme.text} />
          </Pressable>
          <Pressable onPress={() => setSearchOpen(true)} hitSlop={8} accessibilityLabel="검색" style={styles.desktopIconBtn}>
            <Ionicons name="search" size={20} color={theme.text} />
          </Pressable>
          {/* [UX-7 U1] 데스크톱 전용 머리 줄이라 AppHeader의 벨을 못 받는다 — 🔍 다음에 직접 둔다. */}
          <NotificationBell />
        </View>
      ) : (
        <>
          <AppHeader
            title="가계부"
            onSearch={() => setSearchOpen(true)}
            actions={
              <Pressable
                onPress={() => router.push('/ledger-history' as never)}
                hitSlop={8}
                accessibilityLabel="변경 내역"
                style={styles.desktopIconBtn}>
                <Ionicons name="time-outline" size={20} color={theme.text} />
              </Pressable>
            }
          />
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

      {/* [S4] 통계 세그먼트 전용 구성원 선택 — 맨 위에 "나"를 추가한다(§5.2). */}
      <BottomSheetModal visible={statsMemberPickerOpen} onClose={() => setStatsMemberPickerOpen(false)} title="구성원 선택">
        <ListRow
          title="나"
          onPress={() => {
            setStatsMemberId(null);
            setStatsMemberPickerOpen(false);
          }}
        />
        {(familyQ.data ?? [])
          .filter((m) => m.personId !== me?.personId)
          .map((m) => (
            <ListRow
              key={m.personId}
              title={m.name}
              onPress={() => {
                setStatsMemberId(m.personId);
                setStatsMemberPickerOpen(false);
              }}
            />
          ))}
      </BottomSheetModal>

      {basisRow}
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
  cardNote: { fontSize: 12, paddingHorizontal: Spacing.three, paddingTop: Spacing.two },
  basisRow: { paddingHorizontal: Spacing.three, paddingBottom: Spacing.two },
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
