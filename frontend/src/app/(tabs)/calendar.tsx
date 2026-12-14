import { useMemo, useRef, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { format, isSameMonth } from 'date-fns';

import { AppHeader, ErrorState, SearchSheet, SegmentedControl, SortOrderToggle, type SearchResultItem, type SegmentOption } from '@/components/ui';
import { BigMonthGrid } from '@/components/calendar/BigMonthGrid';
import { CalendarFeed } from '@/components/calendar/CalendarFeed';
import { CalendarPhotos } from '@/components/calendar/CalendarPhotos';
import { DayPanel } from '@/components/calendar/DayPanel';
import { DaySection } from '@/components/calendar/DaySection';
import { LayerChips } from '@/components/calendar/LayerChips';
import { MemberChips } from '@/components/calendar/MemberChips';
import { MonthGrid } from '@/components/calendar/MonthGrid';
import { useCalendarMonth, type CalendarLayers } from '@/components/calendar/useCalendarMonth';
import { NotificationBell } from '@/components/notification/NotificationBell';
import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useDiaries } from '@/api/diary';
import { useSchedules } from '@/api/schedule';
import { useSettings } from '@/api/settings';
import { useQuickAddStore } from '@/store/quickAdd';

type Segment = 'calendar' | 'feed' | 'photos';

const SEGMENT_OPTIONS: SegmentOption<Segment>[] = [
  { value: 'calendar', label: '달력' },
  { value: 'feed', label: '피드' },
  { value: 'photos', label: '사진' },
];

function segmentFromView(view: string | undefined): Segment | null {
  if (view === 'calendar' || view === 'feed' || view === 'photos') return view;
  if (view === 'schedule' || view === 'diary') return 'calendar'; // Z15 옛 값 호환
  return null;
}

/**
 * 캘린더 탭(UX-6b, 스펙 33) — [달력][피드][사진] 세그먼트 하나로 재작성. 레이어·구성원 칩으로
 * 네 조회(`useCalendarMonth`)를 거르고, 모바일은 날짜 섹션, 데스크톱은 오른쪽 패널로 그날을 본다.
 */
export default function CalendarScreen() {
  const theme = useTheme();
  const router = useRouter();
  const breakpoint = useBreakpoint();
  const isDesktopLike = breakpoint === 'desktop' || breakpoint === 'wide';
  const openForDate = useQuickAddStore((s) => s.openForDate);
  const settingsQ = useSettings();

  const { view } = useLocalSearchParams<{ view?: string }>();
  const [segment, setSegment] = useState<Segment>(() => segmentFromView(view) ?? 'calendar');
  // [Z15] view 쿼리가 없으면 설정 scheduleDefaultView로 — 설정 도착 전엔 잠정 'calendar', 도착 후 1회 보정.
  const settingsSeededRef = useRef(false);
  if (!settingsSeededRef.current && view == null && settingsQ.data) {
    settingsSeededRef.current = true;
    if (settingsQ.data.scheduleDefaultView === 'INLINE') setSegment('feed');
  }

  const [month, setMonth] = useState(new Date());
  // [Z9] 진입 시 기본 선택 = 오늘(그 달이 이번 달일 때). `month` 초기값이 항상 오늘이라 이 조건은
  // 사실상 항상 참이지만, "이번 달일 때만"이라는 스펙 조건을 코드로 남겨 둔다.
  const [selectedDate, setSelectedDate] = useState<string | null>(() => (isSameMonth(month, new Date()) ? format(new Date(), 'yyyy-MM-dd') : null));
  // [Z5] 레이어 기본값 — 모바일은 지출 off, 데스크톱은 전부 on. 세션 동안만 유지.
  const [layers, setLayers] = useState<CalendarLayers>(() => ({ schedule: true, diary: true, expense: isDesktopLike }));
  const [memberIds, setMemberIds] = useState<number[]>([]);
  const [sortOrder, setSortOrder] = useState<'asc' | 'desc'>('asc');
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');

  const filters = useMemo(() => ({ layers, memberIds }), [layers, memberIds]);
  const cal = useCalendarMonth(month, filters);

  const changeMonth = (m: Date) => {
    setMonth(m);
    setSelectedDate(null); // [Z9] 월을 바꾸면 선택 해제
  };
  const goToday = () => {
    const now = new Date();
    setMonth(now);
    setSelectedDate(format(now, 'yyyy-MM-dd'));
  };
  const selectDate = (d: string) => setSelectedDate((prev) => (prev === d ? null : d));
  const openEvent = (barId: string) => router.push({ pathname: '/collection/[id]', params: { id: Number(barId.replace('event-', '')) } });

  // [Z16] 일정·기록 검색을 합친다.
  const scheduleSearchQ = useSchedules({ q: searchQuery }, { enabled: searchQuery.length > 0 });
  const diarySearchQ = useDiaries({ q: searchQuery }, { enabled: searchQuery.length > 0 });
  const searchResults: SearchResultItem[] = useMemo(() => {
    const schedules = (scheduleSearchQ.data ?? []).map((s) => ({
      id: `s${s.id}`,
      title: s.title,
      subtitle: '일정',
      date: s.allDay ? (s.startDate ?? '') : s.startedAt ? format(new Date(s.startedAt), 'yyyy-MM-dd') : '',
    }));
    const diaries = (diarySearchQ.data ?? []).map((d) => ({ id: `d${d.id}`, title: d.title ?? d.recordedOn, subtitle: '기록', date: d.recordedOn }));
    return [...schedules, ...diaries];
  }, [scheduleSearchQ.data, diarySearchQ.data]);

  const selectSearchResult = (item: SearchResultItem) => {
    if (!item.date) return;
    setMonth(new Date(item.date));
    setSelectedDate(item.date);
    setSegment('calendar');
    setSearchOpen(false);
  };

  const segmentedControl = <SegmentedControl options={SEGMENT_OPTIONS} value={segment} onChange={setSegment} />;

  const monthRow = (
    <View style={styles.monthRow}>
      <View style={styles.monthCenter}>
        <Pressable hitSlop={8} onPress={() => changeMonth(new Date(month.getFullYear(), month.getMonth() - 1, 1))}>
          <Ionicons name="chevron-back" size={22} color={theme.text} />
        </Pressable>
        <Text style={[styles.monthLabel, { color: theme.text }]}>{format(month, 'yyyy년 M월')}</Text>
        <Pressable hitSlop={8} onPress={() => changeMonth(new Date(month.getFullYear(), month.getMonth() + 1, 1))}>
          <Ionicons name="chevron-forward" size={22} color={theme.text} />
        </Pressable>
        <Pressable onPress={goToday} hitSlop={8}>
          <Text style={[styles.todayLink, { color: theme.textSecondary }]}>오늘</Text>
        </Pressable>
      </View>
      {segment === 'feed' && <SortOrderToggle order={sortOrder} onChange={setSortOrder} />}
    </View>
  );

  const chipsRow = (
    <View style={styles.chipsWrap}>
      <LayerChips layers={layers} onChange={setLayers} />
      <MemberChips memberIds={memberIds} onChange={setMemberIds} />
      {!layers.schedule && !layers.diary && !layers.expense && (
        <Text style={[styles.noLayerNote, { color: theme.textSecondary }]}>보이는 레이어가 없어요</Text>
      )}
    </View>
  );

  const body = cal.isError ? (
    <View style={styles.center}>
      <ErrorState message="캘린더를 불러오지 못했습니다." onRetry={cal.refetch} />
    </View>
  ) : segment === 'feed' ? (
    <CalendarFeed month={month} buckets={cal.buckets} sortOrder={sortOrder} transactionsCapped={cal.transactionsCapped} />
  ) : segment === 'photos' ? (
    <CalendarPhotos month={month} buckets={cal.buckets} />
  ) : isDesktopLike ? (
    <View style={styles.desktopSplit}>
      <View style={styles.desktopListPane}>
        <BigMonthGrid
          month={month}
          getBucket={cal.getBucket}
          bars={cal.bars}
          events={cal.events}
          layers={layers}
          scheduleColor={cal.scheduleColor}
          selectedDate={selectedDate}
          onSelectDate={selectDate}
          onPressBar={openEvent}
          onPressEvent={(id) => router.push({ pathname: '/collection/[id]', params: { id } })}
        />
      </View>
      <View style={[styles.desktopDetailPane, { backgroundColor: theme.surface, borderLeftColor: theme.grid }]}>
        {selectedDate != null ? (
          <DayPanel key={selectedDate} date={selectedDate} bucket={cal.getBucket(selectedDate)} />
        ) : (
          <View style={styles.center}>
            <Text style={{ color: theme.textSecondary }}>날짜를 고르면 여기에 보여요.</Text>
          </View>
        )}
      </View>
    </View>
  ) : (
    <ScrollView style={styles.flex} contentContainerStyle={{ paddingBottom: Spacing.five }}>
      <View style={styles.calendarBox}>
        <MonthGrid month={month} markersByDate={cal.markersByDate} bars={cal.bars} selectedDate={selectedDate} onSelectDate={selectDate} onPressBar={openEvent} />
      </View>
      {selectedDate != null && <DaySection date={selectedDate} bucket={cal.getBucket(selectedDate)} />}
    </ScrollView>
  );

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['top']}>
      <SearchSheet
        visible={searchOpen}
        onClose={() => setSearchOpen(false)}
        onQueryChange={setSearchQuery}
        results={searchResults}
        isLoading={scheduleSearchQ.isFetching || diarySearchQ.isFetching}
        onSelect={selectSearchResult}
        placeholder="제목 검색"
      />

      {isDesktopLike ? (
        <View style={styles.desktopHeaderRow}>
          <Text style={[styles.desktopTitle, { color: theme.text }]}>캘린더</Text>
          <View style={styles.desktopSegBox}>{segmentedControl}</View>
          <Pressable onPress={() => setSearchOpen(true)} hitSlop={8} accessibilityLabel="검색" style={styles.desktopIconBtn}>
            <Ionicons name="search" size={20} color={theme.text} />
          </Pressable>
          {/* [UX-7 U1] 데스크톱 전용 머리 줄이라 AppHeader의 벨을 못 받는다 — 🔍 다음에 직접 둔다. */}
          <NotificationBell />
        </View>
      ) : (
        <>
          <AppHeader title="캘린더" onSearch={() => setSearchOpen(true)} />
          <View style={styles.segBox}>{segmentedControl}</View>
        </>
      )}

      {monthRow}
      {chipsRow}

      {body}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  flex: { flex: 1 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: Spacing.four },
  segBox: { paddingHorizontal: Spacing.three, paddingBottom: Spacing.two },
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
  desktopSegBox: { width: 240 },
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
  todayLink: { fontSize: 13, marginLeft: Spacing.one },
  chipsWrap: { paddingHorizontal: Spacing.three, gap: 6, paddingBottom: Spacing.two },
  noLayerNote: { fontSize: 12 },
  calendarBox: { paddingHorizontal: Spacing.two, paddingBottom: Spacing.two },
  desktopSplit: { flex: 1, flexDirection: 'row' },
  desktopListPane: { flex: 1, paddingHorizontal: Spacing.three },
  desktopDetailPane: { width: 360, borderLeftWidth: 1 },
});
