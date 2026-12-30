import { forwardRef, useImperativeHandle, useMemo, useRef, useState } from 'react';
import { ActivityIndicator, KeyboardAvoidingView, Platform, ScrollView, StyleSheet, Text, View, useWindowDimensions } from 'react-native';
import { useRouter } from 'expo-router';
import { AxiosError } from 'axios';
import { Ionicons } from '@expo/vector-icons';
import { format, parseISO } from 'date-fns';

import { CommentComposer } from '@/components/comment/CommentComposer';
import { CommentList } from '@/components/comment/CommentList';
import { BottomSheetModal, Button, DetailTabs, EmptyState, ListRow, MemberAvatar, type DetailTabOption } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useCommentMentionable } from '@/api/comment';
import { useCollection, useCollectionSummary, useDeleteCollection, useLinkCollectionItems } from '@/api/collection';
import { useTimeline } from '@/api/timeline';
import { useTransactions } from '@/api/ledger';
import { useQuickAddStore } from '@/store/quickAdd';
import { useToastStore } from '@/store/toast';
import { confirmAsync } from '@/lib/confirm';
import type { Comment } from '@/domain/comment';
import type { TimelineItem } from '@/domain/types';
import { CandidateImportCard, type CandidateSelection } from './CandidateImportCard';
import { EventCover } from './EventCover';
import { EventForm } from './EventForm';
import { EventTimeline, type EventTimelineFilter, type EventTimelineHandle, type TransactionMeta } from './EventTimeline';
import { formatEventPeriod, formatWonShort } from './format';

export type EventDetailBodyHandle = { openMenu: () => void };

/** [UX-9 W2·2.4] `EventTimelineFilter` 자체는 바꾸지 않는다 — 탭 상태만 'COMMENTS'를 더해 넓힌다. */
type DetailTab = EventTimelineFilter | 'COMMENTS';

const TABS: { value: EventTimelineFilter; label: string }[] = [
  { value: 'ALL', label: '타임라인' },
  { value: 'SCHEDULE', label: '일정' },
  { value: 'TRANSACTION', label: '가계부' },
  { value: 'PHOTO', label: '사진' },
  { value: 'DIARY', label: '글' },
];

/** [UX-9 W16] n이 0/null이면 숫자 없이. */
function commentTabLabel(commentCount: number | null | undefined): string {
  return commentCount && commentCount > 0 ? `💬 코멘트 ${commentCount}` : '💬 코멘트';
}

const EMPTY_SELECTION: CandidateSelection = { transactionIds: [], diaryIds: [], photoIds: [], count: 0 };

function StatCard({ label, value }: { label: string; value: string }) {
  const theme = useTheme();
  return (
    <View style={[styles.statCard, { backgroundColor: theme.surface, borderColor: theme.ring }]}>
      <Text style={[styles.statLabel, { color: theme.textSecondary }]}>{label}</Text>
      <Text style={[styles.statValue, { color: theme.text }]}>{value}</Text>
    </View>
  );
}

/**
 * 이벤트 상세 본문(§2.3). `app/collection/[id].tsx`(모바일 전체 화면)와 이벤트 탭 데스크톱 2단 패널이
 * 같이 쓴다. ⋯ 메뉴의 트리거(버튼)는 호스트의 외부 헤더에 있으므로, `ref.openMenu()`로 열어준다(X21).
 */
export const EventDetailBody = forwardRef<
  EventDetailBodyHandle,
  {
    id: number;
    onClose: () => void;
    initialTab?: 'COMMENTS';
    /** [architecture/65 P2.3] true면 COMMENTS 탭 자체를 추가하지 않는다(신설 모달이 코멘트를
     * 상시 패널로 따로 보여줄 때 — 탭 안에 또 넣으면 중복). 기본 undefined(=false)는 기존과 동일. */
    hideCommentsTab?: boolean;
    /** [architecture/65 P2.3] EventCover 높이. 기본 150(기존과 동일). */
    coverHeight?: number;
  }
>(function EventDetailBody({ id, onClose, initialTab, hideCommentsTab, coverHeight = 150 }, ref) {
    const theme = useTheme();
    const router = useRouter();
    const { height } = useWindowDimensions();
    const openForCollection = useQuickAddStore((s) => s.openForCollection);
    const showToast = useToastStore((s) => s.showToast);
    const scrollRef = useRef<ScrollView>(null);
    /** [architecture/61 P9] 사진 탭 "전체보기" — `EventTimeline`이 이미 계산한 날짜 전체 사진을 그대로 연다. */
    const timelineRef = useRef<EventTimelineHandle>(null);

    const collectionQ = useCollection(id);
    const summaryQ = useCollectionSummary(id);
    const timelineQ = useTimeline(useMemo(() => ({ collectionId: id }), [id]));
    // [problems/27 B1] 타임라인 응답에는 거래유형이 없다 — 옛 상세 화면이 쓰던 조회로 유형·제목을 보강한다.
    const transactionsQ = useTransactions(useMemo(() => ({ collectionId: id, page: 0, size: 200 }), [id]));
    const deleteMut = useDeleteCollection();
    const linkMut = useLinkCollectionItems();
    const mentionableQ = useCommentMentionable('EVENT', id);

    const transactionMeta = useMemo(() => {
      const map = new Map<number, TransactionMeta>();
      for (const t of transactionsQ.data?.content ?? []) {
        if (!t.transactionType) continue; // 마스킹 행 — 유형을 알 수 없다.
        map.set(t.id, { type: t.transactionType, label: t.memo || t.category?.name || null });
      }
      return map;
    }, [transactionsQ.data]);

    const [tab, setTab] = useState<DetailTab>(initialTab ?? 'ALL');
    const [menuOpen, setMenuOpen] = useState(false);
    const [editOpen, setEditOpen] = useState(false);
    const [importOpen, setImportOpen] = useState(false);
    const [importSelection, setImportSelection] = useState<CandidateSelection>(EMPTY_SELECTION);
    const [editingComment, setEditingComment] = useState<Comment | null>(null);

    useImperativeHandle(ref, () => ({ openMenu: () => setMenuOpen(true) }));

    const openItem = (item: TimelineItem, opts?: { tab: 'comments' }) => {
      const tabParam = opts ? { tab: 'comments' } : {};
      if (item.type === 'TRANSACTION') router.push({ pathname: '/transaction/[id]', params: { id: item.id, ...tabParam } });
      else if (item.type === 'SCHEDULE') router.push({ pathname: '/schedule/[id]', params: { id: item.id, ...tabParam } });
      else if (item.type === 'DIARY') router.push({ pathname: '/diary/[id]', params: { id: item.id, ...tabParam } });
    };

    if (collectionQ.isLoading && !collectionQ.data) {
      return (
        <View style={styles.center}>
          <ActivityIndicator />
        </View>
      );
    }

    if (!collectionQ.data) {
      const status = collectionQ.error instanceof AxiosError ? collectionQ.error.response?.status : undefined;
      return <EmptyState text={status === 404 ? '이벤트를 찾을 수 없어요.' : '이벤트를 불러오지 못했습니다.'} />;
    }

    const collection = collectionQ.data;
    const summary = summaryQ.data;
    const days = timelineQ.data?.days ?? [];
    const period = formatEventPeriod(collection.startedAt, collection.endedAt);
    const headLine = [period, collection.tags.length > 0 ? collection.tags.map((t) => `#${t}`).join(' ') : null]
      .filter(Boolean)
      .join(' · ');

    // X18: 사진 탭에서 단건 photoCount(= collection.photoCount) 가 보이는 PHOTO 항목 수보다 크면 안내.
    // [HF-3 P5, architecture/50] 촬영 시각 없는 사진도 이제 보이므로(올린 시각 기준), 이 차이는
    // 권한(다른 사람의 단독 사진 등) 때문에 안 보이는 사진만 남는다 — 계산은 그대로, 문구만 바꾼다.
    const visiblePhotoCount = days.reduce((sum, d) => sum + d.items.filter((i) => i.type === 'PHOTO').length, 0);
    const hiddenPhotoCount = Math.max(0, collection.photoCount - visiblePhotoCount);

    const importFrom = collection.startedAt ? format(parseISO(collection.startedAt), 'yyyy-MM-dd') : null;
    const importTo = collection.endedAt ? format(parseISO(collection.endedAt), 'yyyy-MM-dd') : importFrom;

    const remove = async () => {
      setMenuOpen(false);
      if (await confirmAsync(`'${collection.name}' 이벤트를 삭제할까요? (연결된 항목은 유지됩니다)`)) {
        await deleteMut.mutateAsync(collection.id);
        onClose();
      }
    };

    const runImport = async () => {
      try {
        await linkMut.mutateAsync({
          id: collection.id,
          body: {
            transactionIds: importSelection.transactionIds,
            diaryIds: importSelection.diaryIds,
            photoIds: importSelection.photoIds,
          },
        });
        setImportOpen(false);
        showToast({ message: `${importSelection.count}개를 가져왔어요.` });
      } catch (e) {
        showToast({ message: e instanceof Error ? e.message : '가져오기에 실패했습니다.' });
      }
    };

    // [UX-9 W16] 탭 라벨의 "코멘트 n"은 이벤트 자체의 commentCount(목록·단건과 같은 출처).
    // [architecture/65 P2.3] hideCommentsTab이면 COMMENTS 탭 자체를 안 넣는다(신설 모달 전용).
    const allTabs: DetailTabOption<DetailTab>[] = hideCommentsTab
      ? TABS
      : [...TABS, { value: 'COMMENTS', label: commentTabLabel(collection.commentCount) }];

    return (
      <>
        <KeyboardAvoidingView style={styles.flex} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
          <ScrollView ref={scrollRef} contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
            <EventCover id={collection.id} imageUrl={collection.coverUrl} height={coverHeight} radius={Radius.lg} />
            <Text style={[styles.title, { color: theme.text }]}>{collection.name}</Text>
            {headLine && <Text style={[styles.sub, { color: theme.textSecondary }]}>{headLine}</Text>}

            {(collection.memberIds.length > 0 || collection.guestNames.length > 0) && (
              <View style={styles.avatarRow}>
                {collection.memberIds.map((pid) => (
                  <MemberAvatar key={pid} personId={pid} size="sm" />
                ))}
                {collection.guestNames.map((g) => (
                  <View key={g} style={[styles.guestChip, { backgroundColor: theme.grid }]}>
                    <Text style={{ color: theme.textSecondary, fontSize: 12 }}>{g}</Text>
                  </View>
                ))}
              </View>
            )}

            <View style={styles.statRow}>
              <StatCard label="일정" value={summary ? String(summary.scheduleCount) : '-'} />
              <StatCard label="지출" value={formatWonShort(collection.visibleExpense)} />
              <StatCard label="사진" value={String(collection.photoCount)} />
              <StatCard label="글" value={summary ? String(summary.diaryCount) : '-'} />
            </View>
            <Text style={[styles.noteLine, { color: theme.textSecondary }]}>ⓘ 내가 볼 수 있는 지출만 합산돼요.</Text>

            <DetailTabs tabs={allTabs} value={tab} onChange={setTab} style={styles.tabsMargin} />

            {tab === 'COMMENTS' ? (
              // [UX-9 §2.4, X3] 커버·통계·탭 줄은 그대로 보인다(탭 전환으로 화면이 튀지 않게).
              <>
                <CommentList targetType="EVENT" targetId={collection.id} onEdit={setEditingComment} />
                <Text style={[styles.noteLine, { color: theme.textSecondary }]}>
                  거래·일정·글에 남긴 코멘트는 각 항목에서 볼 수 있어요. 타임라인의 💬 배지를 누르세요.
                </Text>
              </>
            ) : (
              <>
                {timelineQ.isLoading ? (
                  <ActivityIndicator style={styles.timelineLoading} />
                ) : days.length === 0 ? (
                  <View style={styles.emptyTimeline}>
                    <Text style={{ color: theme.textSecondary, fontSize: 14, textAlign: 'center' }}>아직 연결된 기록이 없어요.</Text>
                    {collection.startedAt && (
                      <Button label="기록 가져오기" variant="outline" size="sm" onPress={() => setImportOpen(true)} style={styles.emptyImportBtn} />
                    )}
                  </View>
                ) : (
                  <EventTimeline
                    ref={timelineRef}
                    days={days}
                    filter={tab}
                    collectionId={collection.id}
                    onOpenItem={openItem}
                    onOpenComments={(item) => openItem(item, { tab: 'comments' })}
                    transactionMeta={transactionMeta}
                  />
                )}

                {tab === 'PHOTO' && visiblePhotoCount > 0 && (
                  <Button
                    label="전체보기"
                    variant="outline"
                    size="sm"
                    onPress={() => timelineRef.current?.openAllPhotos()}
                    style={styles.showAllAllBtn}
                  />
                )}

                {tab === 'PHOTO' && hiddenPhotoCount > 0 && (
                  <Text style={[styles.noteLine, { color: theme.textSecondary }]}>여기에 보이지 않는 사진이 {hiddenPhotoCount}장 있어요.</Text>
                )}

                {/* [UX-9 W9] 이벤트 코멘트 탭에서는 이 버튼을 숨긴다 — 여기는 그 외 탭이라 그대로 보인다. */}
                <Button label="＋ 이 이벤트에 추가" onPress={() => openForCollection(collection.id)} style={styles.addButton} />
              </>
            )}
          </ScrollView>

          {tab === 'COMMENTS' && (
            <CommentComposer
              targetType="EVENT"
              targetId={collection.id}
              mentionable={mentionableQ.data ?? []}
              editingComment={editingComment}
              onCancelEdit={() => setEditingComment(null)}
              onSent={() => {
                setEditingComment(null);
                requestAnimationFrame(() => scrollRef.current?.scrollToEnd({ animated: true }));
              }}
            />
          )}
        </KeyboardAvoidingView>

        <BottomSheetModal visible={menuOpen} onClose={() => setMenuOpen(false)} title="이벤트">
          <ListRow
            title="수정"
            leading={<Ionicons name="pencil-outline" size={18} color={theme.textSecondary} />}
            onPress={() => {
              setMenuOpen(false);
              setEditOpen(true);
            }}
          />
          <ListRow
            title="기록 가져오기"
            subtitle={!collection.startedAt ? '기간을 먼저 정하세요' : undefined}
            leading={<Ionicons name="download-outline" size={18} color={collection.startedAt ? theme.textSecondary : theme.textMuted} />}
            disabled={!collection.startedAt}
            onPress={() => {
              setMenuOpen(false);
              setImportOpen(true);
            }}
          />
          <ListRow title="삭제" leading={<Ionicons name="trash-outline" size={18} color={theme.danger} />} onPress={remove} />
        </BottomSheetModal>

        <BottomSheetModal visible={editOpen} onClose={() => setEditOpen(false)} title="이벤트 수정">
          <ScrollView style={{ maxHeight: height * 0.7 }} keyboardShouldPersistTaps="handled">
            {editOpen && (
              <EventForm mode="edit" initial={collection} onCancel={() => setEditOpen(false)} onSaved={() => setEditOpen(false)} />
            )}
          </ScrollView>
        </BottomSheetModal>

        <BottomSheetModal visible={importOpen} onClose={() => setImportOpen(false)} title="기록 가져오기">
          <ScrollView style={{ maxHeight: height * 0.7 }} keyboardShouldPersistTaps="handled">
            {importOpen && (
              <>
                <CandidateImportCard from={importFrom} to={importTo} onSelectionChange={setImportSelection} />
                <Button
                  label={importSelection.count > 0 ? `${importSelection.count}개 가져오기` : '가져오기'}
                  onPress={runImport}
                  disabled={importSelection.count === 0 || linkMut.isPending}
                  loading={linkMut.isPending}
                  style={styles.importButton}
                />
              </>
            )}
          </ScrollView>
        </BottomSheetModal>
      </>
    );
  },
);

const styles = StyleSheet.create({
  flex: { flex: 1 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', paddingVertical: 60 },
  container: { padding: Spacing.three, gap: Spacing.two },
  title: { fontSize: 24, fontWeight: '700', marginTop: Spacing.two },
  sub: { fontSize: 13 },
  avatarRow: { flexDirection: 'row', alignItems: 'center', gap: 6, marginTop: Spacing.two, flexWrap: 'wrap' },
  guestChip: { paddingHorizontal: 8, height: 22, borderRadius: 11, justifyContent: 'center' },
  statRow: { flexDirection: 'row', gap: 6, marginTop: Spacing.three },
  statCard: { flex: 1, borderWidth: 1, borderRadius: Radius.md, padding: 8, alignItems: 'center', gap: 2 },
  statLabel: { fontSize: 11 },
  statValue: { fontSize: 16, fontWeight: '700' },
  noteLine: { fontSize: 12, marginTop: 6 },
  tabsMargin: { marginTop: Spacing.three },
  timelineLoading: { marginTop: Spacing.four },
  emptyTimeline: { alignItems: 'center', paddingVertical: Spacing.four, gap: Spacing.two },
  emptyImportBtn: { marginTop: Spacing.one },
  /** [architecture/61 P9] 사진 탭 이벤트 전체 "전체보기". */
  showAllAllBtn: { alignSelf: 'flex-start', marginTop: Spacing.two },
  addButton: { marginTop: Spacing.four },
  importButton: { marginTop: Spacing.three },
});
