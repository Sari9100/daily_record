import { useMemo } from 'react';
import { Image, Pressable, ScrollView, StyleSheet, Text, View, type DimensionValue } from 'react-native';
import { format, isSameMonth, parse } from 'date-fns';
import { ko } from 'date-fns/locale';

import { EmptyState } from '@/components/ui';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { mediaUrl } from '@/domain/config';
import { usePhotoViewerStore } from '@/store/photoViewer';
import type { DayBucket } from './useCalendarMonth';

/**
 * [Z14] 그 달 사진 격자(날짜 머리). 레이어 칩 무시, 구성원 칩만 적용(버킷에 이미 반영돼 있다).
 * [UX-D V4 ③] 누르면 그날 사진들을 뷰어로 연다("기록으로 이동" 대신) — 기록에 속한 사진이면
 * 뷰어 아래쪽 "기록 보기" 버튼으로 이동은 그대로 유지한다.
 */
export function CalendarPhotos({ month, buckets }: { month: Date; buckets: Map<string, DayBucket> }) {
  const theme = useTheme();
  const openViewer = usePhotoViewerStore((s) => s.open);
  const breakpoint = useBreakpoint();
  const cols = breakpoint === 'desktop' || breakpoint === 'wide' ? 6 : 3;
  const widthPct = `${Math.floor(100 / cols) - 2}%` as DimensionValue;

  const days = useMemo(
    () =>
      [...buckets.values()]
        .filter((b) => isSameMonth(parse(b.date, 'yyyy-MM-dd', new Date()), month) && b.photos.length > 0)
        .map((b) => ({ ...b, photos: [...b.photos].sort((a, c) => (a.takenAt ?? '').localeCompare(c.takenAt ?? '')) }))
        .sort((a, b) => a.date.localeCompare(b.date)),
    [buckets, month],
  );

  if (days.length === 0) {
    return <EmptyState text={'이번 달 사진이 없어요.'} />;
  }

  return (
    <ScrollView contentContainerStyle={styles.list}>
      {days.map((bucket) => (
        <View key={bucket.date} style={styles.dayBlock}>
          <Text style={[styles.dayHeader, { color: theme.text }]}>
            {format(parse(bucket.date, 'yyyy-MM-dd', new Date()), 'M월 d일 (E)', { locale: ko })}
          </Text>
          <View style={styles.grid}>
            {bucket.photos.map((p, i) => {
              const thumb = <Image source={{ uri: mediaUrl(p.url) }} style={[styles.thumb, { width: widthPct, backgroundColor: theme.grid }]} resizeMode="cover" />;
              const dayPhotos = bucket.photos.map((bp) => ({ id: bp.key, url: bp.url, takenAt: bp.takenAt, diaryId: bp.diaryId }));
              return (
                <Pressable key={p.key} onPress={() => openViewer(dayPhotos, i, { type: 'calendar' })}>
                  {thumb}
                </Pressable>
              );
            })}
          </View>
        </View>
      ))}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  list: { padding: Spacing.three, gap: Spacing.four, paddingBottom: 96 },
  dayBlock: { gap: Spacing.two },
  dayHeader: { fontSize: 15, fontWeight: '700' },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 6 },
  thumb: { aspectRatio: 1, borderRadius: Radius.sm },
});
