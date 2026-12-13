import { useMemo } from 'react';
import { Image, Pressable, StyleSheet, View } from 'react-native';
import { useRouter } from 'expo-router';
import { format, subDays } from 'date-fns';

import { Card } from '@/components/ui';
import { useTimeline } from '@/api/timeline';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { mediaUrl } from '@/domain/config';
import { CardError } from './CardError';
import { CardHeading } from './CardHeading';
import { SkeletonBlock } from './SkeletonBlock';

type Thumb = { key: string; url: string; takenAt: string | null; diaryId: number | null };

/** 최근 기록(Y11) — 최근 30일 PHOTO + DIARY의 photos를 촬영·기록 최신순으로 모은다. */
export function RecentPhotosCard() {
  const theme = useTheme();
  const router = useRouter();
  const breakpoint = useBreakpoint();
  const cols = breakpoint === 'desktop' || breakpoint === 'wide' ? 6 : 4;

  const { from, to } = useMemo(() => {
    const now = new Date();
    return { from: format(subDays(now, 29), 'yyyy-MM-dd'), to: format(now, 'yyyy-MM-dd') };
  }, []);
  const timelineQ = useTimeline(useMemo(() => ({ from, to }), [from, to]));

  if (timelineQ.isError) {
    return (
      <Card>
        <CardError message="최근 기록을 불러오지 못했습니다." onRetry={() => timelineQ.refetch()} />
      </Card>
    );
  }
  if (!timelineQ.data) {
    return (
      <Card>
        <SkeletonBlock width="36%" height={12} />
        <View style={styles.photoGrid}>
          {Array.from({ length: cols }).map((_, i) => (
            <SkeletonBlock key={i} width={`${Math.floor(100 / cols) - 2}%`} height={72} />
          ))}
        </View>
      </Card>
    );
  }

  const items = timelineQ.data.days.flatMap((d) => d.items);
  const thumbs: Thumb[] = [];
  for (const item of items) {
    if (item.type === 'PHOTO' && item.thumbnailUrl) {
      thumbs.push({ key: `p-${item.id}`, url: item.thumbnailUrl, takenAt: item.takenAt ?? null, diaryId: null });
    } else if (item.type === 'DIARY') {
      for (const p of item.photos ?? []) {
        thumbs.push({ key: `d-${item.id}-${p.id}`, url: p.url, takenAt: p.takenAt, diaryId: item.id });
      }
    }
  }
  thumbs.sort((a, b) => (b.takenAt ?? '').localeCompare(a.takenAt ?? ''));
  const shown = thumbs.slice(0, cols);

  if (shown.length === 0) return null;

  return (
    <Card>
      <CardHeading>최근 기록</CardHeading>
      <View style={styles.photoGrid}>
        {shown.map((t) => {
          const thumb = (
            <Image source={{ uri: mediaUrl(t.url) }} style={[styles.thumb, { backgroundColor: theme.grid, width: `${Math.floor(100 / cols) - 2}%` }]} resizeMode="cover" />
          );
          return t.diaryId != null ? (
            <Pressable key={t.key} onPress={() => router.push({ pathname: '/diary/[id]', params: { id: t.diaryId as number } })}>
              {thumb}
            </Pressable>
          ) : (
            <View key={t.key}>{thumb}</View>
          );
        })}
      </View>
    </Card>
  );
}

const styles = StyleSheet.create({
  photoGrid: { flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginTop: Spacing.two },
  thumb: { aspectRatio: 1, borderRadius: Radius.sm },
});
