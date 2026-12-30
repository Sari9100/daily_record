import { Fragment, forwardRef, useImperativeHandle, useMemo } from 'react';
import { Image, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { format, parse } from 'date-fns';
import { ko } from 'date-fns/locale';

import { Button, MemberAvatar } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { mediaUrl } from '@/domain/config';
import type { TransactionType } from '@/domain/ledger';
import type { TimelineDay, TimelineItem, TimelineItemType } from '@/domain/types';
import { formatWon } from '@/lib/amount';
import { usePhotoViewerStore, type ViewerPhoto } from '@/store/photoViewer';

export type EventTimelineFilter = 'ALL' | TimelineItemType;

/**
 * [problems/27 B1] 타임라인 응답(`TimelineItem`)에는 거래유형이 없다(백엔드 `TimelineRow`에 없음) —
 * 호출부가 이벤트에 연결된 거래 목록(`useTransactions`)을 따로 조회해 id → 유형·제목(메모/카테고리)을
 * 맞춰 넘긴다. 맵에 없는 id(드묾 — 타임라인엔 마스킹 행이 없다)는 유형을 모르는 것으로 처리한다.
 */
export type TransactionMeta = { type: TransactionType; label: string | null };

/** [architecture/61 P4, 이후 수정] `PHOTO_GROUP`은 "연속된 PHOTO + 같은 diaryId"로 쪼갠 런(run)
 * 하나다 — `diaryId`가 그 런 전체의 실제 diaryId(없으면 null="기록 없음", 라벨용). 예전엔 diaryId
 * 유무(boolean)로만 나눠서 서로 다른 기록의 사진이 "사진 N장"이라는 이름 없는 묶음 하나로 뭉쳐
 * 보였다(사용자 피드백 — "어느 기록 사진인지 헷갈림") — 이제 실제 diaryId로 나눠 기록별로 라벨을
 * 붙인다. */
type Row = { kind: 'ITEM'; item: TimelineItem } | { kind: 'PHOTO_GROUP'; items: TimelineItem[]; diaryId: number | null };

const ICON: Record<TimelineItemType, keyof typeof Ionicons.glyphMap> = {
  SCHEDULE: 'calendar-outline',
  TRANSACTION: 'cash-outline',
  DIARY: 'document-text-outline',
  PHOTO: 'image-outline',
};

function dayLabel(dateKey: string): string {
  const d = parse(dateKey, 'yyyy-MM-dd', new Date());
  return format(d, 'M월 d일 (E)', { locale: ko });
}

/**
 * X7 탭 필터 + X8 같은 날 연속 PHOTO 묶기. 사진 탭은 PHOTO 타입 + 사진이 붙은 DIARY 항목도 포함한다
 * (백엔드가 기록에 붙은 사진을 DIARY 항목의 썸네일로도 중복 노출하는 것과 같은 설계, R-a.2).
 *
 * [이후 수정 — 사용자 피드백] 기록의 정렬 시각은 그 기록 사진 중 가장 이른 시각이라(한 날짜에
 * 기록이 여러 개면) 기록들이 먼저 쭉 나오고 사진들은 그 뒤에 시간순으로(기록과 뒤섞여) 나오는
 * 것처럼 보였다 — "어느 기록 사진인지 헷갈림"이 라벨만으론 다 풀리지 않았다. 그래서 같은 날 안에서는
 * 기록이 있는 사진을 원래 시간 위치가 아니라 **그 기록 행 바로 다음**으로 모아 붙인다(기록1→사진1→
 * 기록2→사진2 순). "기록 없음" 사진은 기존처럼 시간순 연속 런으로 묶는다.
 */
function buildRows(items: TimelineItem[], filter: EventTimelineFilter): Row[] {
  const filtered =
    filter === 'ALL'
      ? items
      : filter === 'PHOTO'
        ? items.filter((i) => i.type === 'PHOTO' || (i.type === 'DIARY' && (i.photoCount ?? 0) > 0))
        : items.filter((i) => i.type === filter);

  const presentDiaryIds = new Set<number>();
  for (const item of filtered) {
    if (item.type === 'DIARY') presentDiaryIds.add(item.id);
  }

  // 기록별로 그 사진들을 먼저 모아둔다(원래 시간 순서 유지) — 기록 행을 만날 때 한 번에 붙인다.
  const photosByDiary = new Map<number, TimelineItem[]>();
  for (const item of filtered) {
    if (item.type === 'PHOTO' && item.diaryId != null && presentDiaryIds.has(item.diaryId)) {
      const list = photosByDiary.get(item.diaryId);
      if (list) list.push(item);
      else photosByDiary.set(item.diaryId, [item]);
    }
  }

  const rows: Row[] = [];
  for (const item of filtered) {
    if (item.type === 'PHOTO') {
      const diaryId = item.diaryId ?? null;
      if (diaryId != null && presentDiaryIds.has(diaryId)) {
        continue; // 그 기록 행을 만날 때 이미(또는 곧) 한 번에 붙는다 — 원래 자리에서는 건너뛴다.
      }
      // "기록 없음"(또는 기록은 있지만 이 날 목록엔 없는 드문 경우) — 연속 런으로 묶는다.
      const last = rows[rows.length - 1];
      if (last?.kind === 'PHOTO_GROUP' && last.diaryId === diaryId) {
        last.items.push(item);
        continue;
      }
      rows.push({ kind: 'PHOTO_GROUP', items: [item], diaryId });
      continue;
    }
    rows.push({ kind: 'ITEM', item });
    if (item.type === 'DIARY') {
      const photos = photosByDiary.get(item.id);
      if (photos) {
        rows.push({ kind: 'PHOTO_GROUP', items: photos, diaryId: item.id });
      }
    }
  }
  return rows;
}

/** [UX-D V4 ①] photos에 id가 있으면 각 썸네일을 누를 때 그 id로 뷰어를 연다. */
function PhotoThumbs({ photos, onPressPhoto }: { photos: { id: number; url: string }[]; onPressPhoto?: (photoId: number) => void }) {
  const theme = useTheme();
  return (
    <View style={styles.photoRow}>
      {photos.slice(0, 4).map((p) => {
        const img = <Image source={{ uri: mediaUrl(p.url) }} style={[styles.photoThumb, { backgroundColor: theme.grid }]} resizeMode="cover" />;
        return onPressPhoto ? (
          <Pressable key={p.id} onPress={() => onPressPhoto(p.id)}>
            {img}
          </Pressable>
        ) : (
          <View key={p.id}>{img}</View>
        );
      })}
    </View>
  );
}

/** [B1] 지출→'-'+danger, 수입→'+'+success, 이체·유형 모름→부호 없이 textSecondary. */
function amountStyle(meta: TransactionMeta | undefined, theme: ReturnType<typeof useTheme>): { prefix: string; color: string } {
  if (meta?.type === 'EXPENSE') return { prefix: '-', color: theme.danger };
  if (meta?.type === 'INCOME') return { prefix: '+', color: theme.success };
  return { prefix: '', color: theme.textSecondary };
}

function ItemRow({
  item,
  onPress,
  onOpenComments,
  onOpenPhoto,
  transactionMeta,
  hideDiaryThumbs,
}: {
  item: TimelineItem;
  onPress: () => void;
  /** [UX-9 W17] PHOTO는 이 행에 오지 않으므로 항상 호출 가능. */
  onOpenComments?: () => void;
  /** [UX-D V4 ①] 기록 행 안의 사진 썸네일을 누르면(행 나머지는 지금처럼 기록으로 이동). */
  onOpenPhoto?: (photoId: number) => void;
  transactionMeta: Map<number, TransactionMeta>;
  /** [architecture/65 P1-1, 이후 수정] ALL·PHOTO 탭에서 true — 그 사진들은 기록 제목이 라벨로
   * 붙은 PHOTO_GROUP으로 같은 탭에 이미(커버리지 손실 없이, 최대 4장 캡 없이) 보이므로 DIARY 행의
   * 인라인 썸네일 줄만 생략한다(제목·배지·아바타는 그대로 둔다). */
  hideDiaryThumbs?: boolean;
}) {
  const theme = useTheme();
  const pressable = item.type !== 'PHOTO';
  const diaryPhotos = item.type === 'DIARY' && !hideDiaryThumbs ? (item.photos ?? []) : [];
  const meta = item.type === 'TRANSACTION' ? transactionMeta.get(item.id) : undefined;
  const amount = item.type === 'TRANSACTION' && item.amount != null ? amountStyle(meta, theme) : null;
  const commentCount = item.commentCount ?? 0;

  const title =
    item.type === 'DIARY'
      ? `"${item.title ?? '비공개'}"`
      : item.type === 'TRANSACTION'
        ? item.title ?? meta?.label ?? '거래' // [B1] 타임라인엔 마스킹 행이 없다 — null은 "메모 없음"일 뿐.
        : item.title ?? '(비공개)';

  const content = (
    <View style={styles.row}>
      <Text style={[styles.time, { color: theme.textSecondary }]}>{item.time ?? ''}</Text>
      <View style={[styles.kindBox, { backgroundColor: theme.grid }]}>
        <Ionicons name={ICON[item.type]} size={14} color={theme.textSecondary} />
      </View>
      <View style={styles.grow}>
        <View style={styles.titleLine}>
          <Text style={[styles.title, { color: theme.text }]} numberOfLines={1}>
            {title}
          </Text>
          {(item.type === 'TRANSACTION' || item.type === 'DIARY') && item.createdBy != null && (
            <MemberAvatar personId={item.createdBy} size="sm" />
          )}
          {/* [UX-9 W17] 배지를 누르면 그 항목의 코멘트 탭, 행 나머지는 첫 탭(기존 동작). */}
          {commentCount > 0 && onOpenComments && (
            <Pressable onPress={onOpenComments} hitSlop={6}>
              <Text style={[styles.commentBadge, { color: theme.textSecondary }]}>💬 {commentCount}</Text>
            </Pressable>
          )}
        </View>
        {diaryPhotos.length > 0 && <PhotoThumbs photos={diaryPhotos} onPressPhoto={onOpenPhoto} />}
      </View>
      {amount && (
        <Text style={[styles.amount, { color: amount.color }]}>
          {amount.prefix}
          {formatWon(item.amount as number)}
        </Text>
      )}
    </View>
  );

  if (!pressable) return content;
  return <Pressable onPress={onPress}>{content}</Pressable>;
}

/** [HF-3 P3, architecture/50] 촬영 시각을 몰라 올린 시각 기준으로 놓인 사진. */
function isUploadTimeFallback(item: TimelineItem): boolean {
  return item.type === 'PHOTO' && item.takenAt == null;
}

/** [architecture/61 P4~P5] `label`이 있으면 그대로 쓴다("기록 없음 · 사진 N장") — 없으면 기존처럼 "사진 N장". */
function PhotoGroupRow({ items, onOpenPhoto, label }: { items: TimelineItem[]; onOpenPhoto?: (photoId: number) => void; label?: string }) {
  const theme = useTheme();
  const photos = items
    .filter((i): i is TimelineItem & { thumbnailUrl: string } => !!i.thumbnailUrl)
    .map((i) => ({ id: i.id, url: i.thumbnailUrl }));
  const hasUploadTimeFallback = items.some(isUploadTimeFallback);
  return (
    <View style={styles.row}>
      <Text style={styles.time} />
      <View style={[styles.kindBox, { backgroundColor: theme.grid }]}>
        <Ionicons name={ICON.PHOTO} size={14} color={theme.textSecondary} />
      </View>
      <View style={styles.grow}>
        <Text style={[styles.title, { color: theme.textSecondary }]}>{label ?? `사진 ${items.length}장`}</Text>
        <PhotoThumbs photos={photos} onPressPhoto={onOpenPhoto} />
        {/* [P4] 묶음 안에 촬영 시각 없는 사진이 하나라도 있으면 한 줄 안내(기존 캡션 크기). */}
        {hasUploadTimeFallback && (
          <Text style={[styles.noteLine, { color: theme.textSecondary }]}>촬영 시각이 없는 사진은 올린 시각으로 놓았어요</Text>
        )}
      </View>
    </View>
  );
}

/**
 * [UX-D V4 ①, architecture/61 P6·P8~P10] 보이는(필터 적용 후) 순서 그대로 사진을 평탄화한다.
 * `groupKeyOf`가 묶음 식별자를 정한다 — 썸네일 클릭(개별 사진 열기)은 날짜+diaryId로 세밀하게
 * (`${date}:${diaryId ?? 'none'}`, P6), "전체보기" 둘 다(날짜별·이벤트 전체)는 날짜 단위로만
 * (P10) — 날짜별 전체보기는 범위가 그 하루뿐이라 결과적으로 묶음이 하나뿐(버튼 안 보임, P8).
 */
function flattenPhotos(
  visibleDays: { date: string; rows: Row[] }[],
  groupKeyOf: (date: string, diaryId: number | null) => string,
  /** [architecture/65 P1-2, 이후 수정] ALL·PHOTO 탭에서는 false — 그 탭들은 DIARY 행의 사진을
   * 라벨 붙은 PHOTO_GROUP으로만 보여주므로(ItemRow도 같은 조건으로 인라인 썸네일을 숨김) 여기서
   * 또 모으면 "전체보기"/뷰어 캐러셀에 중복이 생긴다. */
  includeDiaryThumbs: boolean,
): ViewerPhoto[] {
  const photos: ViewerPhoto[] = [];
  for (const d of visibleDays) {
    for (const row of d.rows) {
      if (row.kind === 'PHOTO_GROUP') {
        for (const item of row.items) {
          if (item.thumbnailUrl) {
            photos.push({
              id: item.id,
              url: item.thumbnailUrl,
              takenAt: item.takenAt ?? null,
              groupKey: groupKeyOf(d.date, item.diaryId ?? null),
            });
          }
        }
      } else if (includeDiaryThumbs && row.item.type === 'DIARY') {
        for (const p of row.item.photos ?? []) {
          photos.push({ id: p.id, url: p.url, takenAt: p.takenAt, groupKey: groupKeyOf(d.date, row.item.id) });
        }
      }
    }
  }
  return photos;
}

/** [architecture/61 P4] 날짜에 사진이 하나라도 있는지(PHOTO 행 또는 사진 붙은 DIARY 행) — "전체보기" 노출 조건. */
function dayHasPhotos(rows: Row[]): boolean {
  return rows.some((r) => r.kind === 'PHOTO_GROUP' || (r.item.type === 'DIARY' && (r.item.photoCount ?? 0) > 0));
}

/** [architecture/61 P9] `EventDetailBody.tsx`가 "전체보기" 버튼을 ref로 트리거할 수 있게 노출. */
export type EventTimelineHandle = { openAllPhotos: () => void };

/** X7·X8 — 날짜별 통합 타임라인(오래된 순, 서버 응답 순서 그대로). */
export const EventTimeline = forwardRef<
  EventTimelineHandle,
  {
    days: TimelineDay[];
    filter: EventTimelineFilter;
    /** [UX-D V4 ①·V7] 사진 뷰어의 이벤트 문맥 — 대표 사진 지정 버튼이 이 id로 PUT한다. */
    collectionId: number;
    onOpenItem: (item: TimelineItem) => void;
    /** [UX-9 W17] 💬 n 배지를 눌렀을 때 — PHOTO는 배지가 없어 호출되지 않는다. */
    onOpenComments?: (item: TimelineItem) => void;
    /** [B1] id → 거래유형·제목 보강(§2.3 EventDetailBody가 `useTransactions`로 만든다). */
    transactionMeta: Map<number, TransactionMeta>;
  }
>(function EventTimeline({ days, filter, collectionId, onOpenItem, onOpenComments, transactionMeta }, ref) {
  const theme = useTheme();
  const openViewer = usePhotoViewerStore((s) => s.open);
  const visibleDays = useMemo(
    () =>
      days
        .map((d) => ({ date: d.date, rows: buildRows(d.items, filter) }))
        .filter((d) => d.rows.length > 0),
    [days, filter],
  );
  // [architecture/64 방식 재사용] 기록별 PHOTO_GROUP 라벨에 쓸 제목 — 새 API 없이 같은 응답의
  // DIARY 항목에서 id→title 맵을 만든다. 탭 필터와 무관하게 days 전체에서 구한다(어느 탭이든
  // 필요하면 바로 찾게).
  const diaryTitles = useMemo(() => {
    const map = new Map<number, string | null>();
    for (const d of days) {
      for (const item of d.items) {
        if (item.type === 'DIARY') map.set(item.id, item.title);
      }
    }
    return map;
  }, [days]);
  // [이후 수정] ALL·PHOTO 탭은 기록에 속한 사진을 기록 행의 인라인 썸네일(최대 4장 캡)이 아니라
  // 라벨 붙은 PHOTO_GROUP(캡 없음, §독립 PHOTO 행이 전체를 커버)으로만 보여준다 — 어느 탭이든
  // 같은 사진이 두 번 보이지 않게. DIARY(글) 탭은 PHOTO_GROUP 자체가 안 생기므로(필터가 PHOTO
  // 타입을 거름) 기록 인라인 썸네일을 그대로 쓴다.
  const dedupeDiaryPhotos = filter === 'ALL' || filter === 'PHOTO';
  // [P6] 개별 썸네일 클릭 — 날짜+diaryId로 세밀하게 묶어 "이전/다음 묶음"이 의미 있게 움직인다.
  const allPhotos = useMemo(
    () => flattenPhotos(visibleDays, (date, diaryId) => `${date}:${diaryId ?? 'none'}`, !dedupeDiaryPhotos),
    [visibleDays, dedupeDiaryPhotos],
  );
  // [P9~P10] "전체보기"(날짜별·이벤트 전체 공용) — 날짜 단위로만 묶는다.
  const allPhotosByDate = useMemo(
    () => flattenPhotos(visibleDays, (date) => date, !dedupeDiaryPhotos),
    [visibleDays, dedupeDiaryPhotos],
  );

  useImperativeHandle(
    ref,
    () => ({
      openAllPhotos: () => {
        if (allPhotosByDate.length === 0) return;
        openViewer(allPhotosByDate, 0, { type: 'event', collectionId });
      },
    }),
    [allPhotosByDate, openViewer, collectionId],
  );

  const onOpenPhoto = (photoId: number) => {
    const index = allPhotos.findIndex((p) => p.id === photoId);
    if (index === -1) return;
    openViewer(allPhotos, index, { type: 'event', collectionId });
  };

  // [P8] 그 날짜만 — 묶음 구분 없이(전부 같은 groupKey, 버튼 자동 숨김) 기록 유무 안 가리고 다 모아 연다.
  const openDayAll = (date: string, rows: Row[]) => {
    const photos = flattenPhotos([{ date, rows }], () => date, !dedupeDiaryPhotos);
    if (photos.length === 0) return;
    openViewer(photos, 0, { type: 'event', collectionId });
  };

  return (
    <View>
      {visibleDays.map((d) => (
        <Fragment key={d.date}>
          <Text style={[styles.dayHeader, { color: theme.text }]}>{dayLabel(d.date)}</Text>
          {d.rows.map((row, i) =>
            row.kind === 'PHOTO_GROUP' ? (
              <PhotoGroupRow
                key={`photo-${i}`}
                items={row.items}
                onOpenPhoto={onOpenPhoto}
                label={
                  row.diaryId == null
                    ? `기록 없음 · 사진 ${row.items.length}장`
                    : `"${diaryTitles.get(row.diaryId) ?? '비공개'}" · 사진 ${row.items.length}장`
                }
              />
            ) : (
              <ItemRow
                key={`${row.item.type}-${row.item.id}`}
                item={row.item}
                onPress={() => onOpenItem(row.item)}
                onOpenComments={onOpenComments ? () => onOpenComments(row.item) : undefined}
                onOpenPhoto={onOpenPhoto}
                transactionMeta={transactionMeta}
                hideDiaryThumbs={dedupeDiaryPhotos}
              />
            ),
          )}
          {dayHasPhotos(d.rows) && (
            <Button label="전체보기" variant="outline" size="sm" onPress={() => openDayAll(d.date, d.rows)} style={styles.showAllBtn} />
          )}
        </Fragment>
      ))}
    </View>
  );
});

const styles = StyleSheet.create({
  dayHeader: { fontSize: 13, fontWeight: '700', marginTop: Spacing.four, marginBottom: 6 },
  /** [architecture/61 P8] 날짜 섹션 맨 아래 "전체보기". */
  showAllBtn: { alignSelf: 'flex-start', marginTop: 6 },
  row: { flexDirection: 'row', gap: 10, alignItems: 'flex-start', paddingVertical: 7 },
  time: { width: 42, fontSize: 12, paddingTop: 2 },
  kindBox: { width: 26, height: 26, borderRadius: Radius.sm, alignItems: 'center', justifyContent: 'center' },
  grow: { flex: 1, minWidth: 0, gap: 4 },
  titleLine: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  title: { flex: 1, fontSize: 15 },
  commentBadge: { fontSize: 12 },
  amount: { fontSize: 14, fontWeight: '700' },
  photoRow: { flexDirection: 'row', gap: 6 },
  photoThumb: { width: 44, height: 44, borderRadius: Radius.sm },
  // [HF-3 P4] EventDetailBody.tsx의 noteLine과 같은 캡션 크기(12).
  noteLine: { fontSize: 12 },
});
