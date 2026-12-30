import { useEffect, useMemo, useRef, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { parseISO } from 'date-fns';

import { AppHeader, BottomSheetModal, Chip, EmptyState, ErrorState, ListRow } from '@/components/ui';
import { EventCard } from '@/components/event/EventCard';
import { EventDetailBody, type EventDetailBodyHandle } from '@/components/event/EventDetailBody';
import { EventDetailModal } from '@/components/event/EventDetailModal';
import { EventMiniCard } from '@/components/event/EventMiniCard';
import { Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useCollections, type CollectionListFilters } from '@/api/collection';
import { useFamilyMembers } from '@/api/schedule';
import { useTags } from '@/api/tag';
import { useEventCreateStore } from '@/store/eventCreate';
import type { Collection, CollectionStatus } from '@/domain/collection';

const GROUP_LABEL: Record<CollectionStatus, string> = {
  ONGOING: '진행 중',
  UPCOMING: '다가오는 이벤트',
  PAST: '지난 이벤트',
  UNDATED: '날짜 미정',
};
const GROUP_ORDER: CollectionStatus[] = ['ONGOING', 'UPCOMING', 'PAST', 'UNDATED'];

type FilterKind = 'year' | 'tag' | 'member' | null;

/** 이벤트 탭(§2.2 재작성 — X2~X4 상태별 묶음 카드, X19 데스크톱 2단). */
export function EventsScreen() {
  const theme = useTheme();
  const router = useRouter();
  const breakpoint = useBreakpoint();
  const isDesktopLike = breakpoint === 'desktop' || breakpoint === 'wide';
  const openEventCreate = useEventCreateStore((s) => s.open);
  const bodyRef = useRef<EventDetailBodyHandle>(null);

  const [year, setYear] = useState<number | null>(null);
  const [tagId, setTagId] = useState<number | null>(null);
  const [memberId, setMemberId] = useState<number | null>(null);
  const [filterSheet, setFilterSheet] = useState<FilterKind>(null);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [modalOpen, setModalOpen] = useState(false);

  const filters: CollectionListFilters = useMemo(
    () => ({ year: year ?? undefined, tagId: tagId ?? undefined, memberId: memberId ?? undefined }),
    [year, tagId, memberId],
  );
  const hasFilter = year != null || tagId != null || memberId != null;

  const baseListQ = useCollections(); // X4: 연도 목록은 필터 없는 목록에서 만든다
  const listQ = useCollections(filters);
  const tagsQ = useTags();
  const membersQ = useFamilyMembers();

  const years = useMemo(() => {
    const set = new Set<number>();
    for (const c of baseListQ.data ?? []) {
      if (c.startedAt) set.add(parseISO(c.startedAt).getFullYear());
    }
    return [...set].sort((a, b) => b - a);
  }, [baseListQ.data]);

  const tagName = tagId != null ? tagsQ.data?.find((t) => t.id === tagId)?.name : undefined;
  const memberName = memberId != null ? membersQ.data?.find((m) => m.personId === memberId)?.name : undefined;

  const clearFilters = () => {
    setYear(null);
    setTagId(null);
    setMemberId(null);
  };

  const groups = useMemo(() => {
    const byStatus = new Map<CollectionStatus, Collection[]>();
    for (const c of listQ.data ?? []) {
      (byStatus.get(c.status) ?? byStatus.set(c.status, []).get(c.status)!).push(c);
    }
    return GROUP_ORDER.map((status) => ({ status, items: byStatus.get(status) ?? [] })).filter((g) => g.items.length > 0);
  }, [listQ.data]);

  // 목록이 바뀌어 선택한 이벤트가 사라지면(삭제·필터) 선택을 해제한다(§2.2).
  useEffect(() => {
    if (selectedId != null && !(listQ.data ?? []).some((c) => c.id === selectedId)) {
      setSelectedId(null);
      setModalOpen(false);
    }
  }, [listQ.data, selectedId]);

  const openCollection = (c: Collection) => {
    if (isDesktopLike) {
      setSelectedId(c.id);
      return;
    }
    router.push({ pathname: '/collection/[id]', params: { id: c.id } });
  };

  const filterRow = (
    <View style={styles.chipRow}>
      <Chip label="전체" selected={!hasFilter} onPress={clearFilters} />
      <Chip label={year != null ? `${year} ▾` : '연도 ▾'} selected={year != null} onPress={() => setFilterSheet('year')} />
      <Chip label={tagName ? `#${tagName} ▾` : '태그 ▾'} selected={tagId != null} onPress={() => setFilterSheet('tag')} />
      <Chip label={memberName ? `${memberName} ▾` : '구성원 ▾'} selected={memberId != null} onPress={() => setFilterSheet('member')} />
    </View>
  );

  const listBody = (
    <ScrollView contentContainerStyle={listQ.data?.length === 0 ? styles.emptyBox : styles.list}>
      {filterRow}
      {listQ.isLoading ? (
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      ) : listQ.isError ? (
        <ErrorState
          message={`이벤트를 불러오지 못했습니다.${listQ.error instanceof Error ? `\n${listQ.error.message}` : ''}`}
          onRetry={listQ.refetch}
        />
      ) : (listQ.data ?? []).length === 0 ? (
        <EmptyState
          text={
            hasFilter
              ? '조건에 맞는 이벤트가 없어요.'
              : "아직 이벤트가 없어요. '이벤트 만들기'로 여행·행사를 묶어 보세요."
          }
        />
      ) : (
        groups.map((group) => (
          <View key={group.status} style={styles.group}>
            <Text style={[styles.groupLabel, { color: theme.text }]}>{GROUP_LABEL[group.status]}</Text>
            {group.status === 'ONGOING' ? (
              group.items.map((c) => (
                <EventCard key={c.id} collection={c} selected={isDesktopLike && selectedId === c.id} onPress={() => openCollection(c)} />
              ))
            ) : (
              <View style={styles.grid}>
                {group.items.map((c) => (
                  <EventMiniCard key={c.id} collection={c} onPress={() => openCollection(c)} />
                ))}
              </View>
            )}
          </View>
        ))
      )}
      {hasFilter && (listQ.data ?? []).length === 0 && !listQ.isLoading && (
        <Pressable onPress={clearFilters} style={styles.clearFilterBtn}>
          <Text style={{ color: theme.primaryInk, fontSize: 14, fontWeight: '600' }}>필터 지우기</Text>
        </Pressable>
      )}
    </ScrollView>
  );

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: theme.background }]} edges={['top']}>
      {selectedId != null && modalOpen && <EventDetailModal id={selectedId} onClose={() => setModalOpen(false)} />}

      <AppHeader title="이벤트" links={[{ label: '이벤트 만들기', onPress: openEventCreate }]} />

      <BottomSheetModal visible={filterSheet === 'year'} onClose={() => setFilterSheet(null)} title="연도">
        <ListRow title="전체" onPress={() => { setYear(null); setFilterSheet(null); }} />
        {years.map((y) => (
          <ListRow key={y} title={String(y)} onPress={() => { setYear(y); setFilterSheet(null); }} />
        ))}
      </BottomSheetModal>

      <BottomSheetModal visible={filterSheet === 'tag'} onClose={() => setFilterSheet(null)} title="태그">
        <ListRow title="전체" onPress={() => { setTagId(null); setFilterSheet(null); }} />
        {(tagsQ.data ?? []).map((t) => (
          <ListRow key={t.id} title={`#${t.name}`} onPress={() => { setTagId(t.id); setFilterSheet(null); }} />
        ))}
      </BottomSheetModal>

      <BottomSheetModal visible={filterSheet === 'member'} onClose={() => setFilterSheet(null)} title="구성원">
        <ListRow title="전체" onPress={() => { setMemberId(null); setFilterSheet(null); }} />
        {(membersQ.data ?? []).map((m) => (
          <ListRow key={m.personId} title={m.name} onPress={() => { setMemberId(m.personId); setFilterSheet(null); }} />
        ))}
      </BottomSheetModal>

      {isDesktopLike ? (
        <View style={styles.desktopSplit}>
          <View style={styles.desktopListPane}>{listBody}</View>
          <View
            style={[
              styles.desktopDetailPane,
              { width: breakpoint === 'wide' ? 440 : 380, backgroundColor: theme.surface, borderLeftColor: theme.grid },
            ]}>
            <View style={[styles.desktopDetailHead, { borderBottomColor: theme.grid }]}>
              <Text style={[styles.desktopDetailTitle, { color: theme.text }]}>이벤트</Text>
              {selectedId != null && (
                <View style={styles.desktopDetailActions}>
                  <Pressable hitSlop={8} onPress={() => setModalOpen(true)} accessibilityLabel="크게 보기">
                    <Ionicons name="expand-outline" size={20} color={theme.text} />
                  </Pressable>
                  <Pressable hitSlop={8} onPress={() => bodyRef.current?.openMenu()} accessibilityLabel="이벤트 메뉴">
                    <Ionicons name="ellipsis-horizontal" size={20} color={theme.text} />
                  </Pressable>
                  <Pressable
                    hitSlop={8}
                    onPress={() => {
                      setSelectedId(null);
                      setModalOpen(false);
                    }}
                    accessibilityLabel="선택 해제">
                    <Ionicons name="close" size={20} color={theme.text} />
                  </Pressable>
                </View>
              )}
            </View>
            <View style={styles.desktopDetailBody}>
              {selectedId != null ? (
                <EventDetailBody ref={bodyRef} key={selectedId} id={selectedId} onClose={() => setSelectedId(null)} />
              ) : (
                <View style={styles.center}>
                  <EmptyState text="이벤트를 고르면 여기에 보여요." />
                </View>
              )}
            </View>
          </View>
        </View>
      ) : (
        listBody
      )}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: Spacing.four },
  list: { paddingHorizontal: Spacing.three, paddingBottom: 96 },
  emptyBox: { flexGrow: 1, paddingHorizontal: Spacing.three },
  chipRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, paddingVertical: Spacing.two },
  group: { marginTop: Spacing.two },
  groupLabel: { fontSize: 13, fontWeight: '700', marginBottom: 4 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 10 },
  clearFilterBtn: { alignSelf: 'center', marginTop: Spacing.three },
  desktopSplit: { flex: 1, flexDirection: 'row' },
  desktopListPane: { flex: 1 },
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
  desktopDetailActions: { flexDirection: 'row', gap: Spacing.three, alignItems: 'center' },
  desktopDetailBody: { flex: 1 },
});
