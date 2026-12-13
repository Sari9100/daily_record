import { useMemo } from 'react';
import { Image, Pressable, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { format, subYears } from 'date-fns';

import { Card } from '@/components/ui';
import { useTimeline } from '@/api/timeline';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { mediaUrl } from '@/domain/config';
import { CardError } from './CardError';
import { CardHeading } from './CardHeading';
import { SkeletonBlock } from './SkeletonBlock';

const MAX_THUMBS = 3;

/** 작년 오늘(Y10) — 기록이 있으면 그 기록+사진, 없으면 사진만. 둘 다 없으면 카드 없음. */
export function LastYearCard() {
  const theme = useTheme();
  const router = useRouter();
  const lastYearDate = useMemo(() => format(subYears(new Date(), 1), 'yyyy-MM-dd'), []);
  const timelineQ = useTimeline(useMemo(() => ({ date: lastYearDate }), [lastYearDate]));

  if (timelineQ.isError) {
    return (
      <Card>
        <CardError message="작년 오늘을 불러오지 못했습니다." onRetry={() => timelineQ.refetch()} />
      </Card>
    );
  }
  if (!timelineQ.data) {
    return (
      <Card>
        <SkeletonBlock width="40%" height={12} />
        <SkeletonBlock width="90%" height={12} style={styles.skeletonGap} />
      </Card>
    );
  }

  const items = timelineQ.data.days.flatMap((d) => d.items);
  const diary = items.find((i) => i.type === 'DIARY');
  const photos = items.filter((i) => i.type === 'PHOTO');

  if (!diary && photos.length === 0) return null;

  const title = `작년 오늘 · ${format(subYears(new Date(), 1), 'yyyy년 M월 d일')}`;
  const thumbs = diary ? (diary.photos ?? []).slice(0, MAX_THUMBS).map((p) => p.url) : photos.slice(0, MAX_THUMBS).map((p) => p.thumbnailUrl).filter((u): u is string => !!u);
  const photoCount = diary ? diary.photoCount ?? 0 : photos.length;

  const content = (
    <>
      <Text style={[styles.summary, { color: theme.text }]}>
        {diary ? `"${diary.title ?? '비공개'}" · 사진 ${photoCount}장` : `사진 ${photoCount}장`}
      </Text>
      {thumbs.length > 0 && (
        <View style={styles.photoRow}>
          {thumbs.map((url, i) => (
            <Image key={i} source={{ uri: mediaUrl(url) }} style={[styles.thumb, { backgroundColor: theme.grid }]} resizeMode="cover" />
          ))}
        </View>
      )}
    </>
  );

  return (
    <Card>
      <CardHeading>{title}</CardHeading>
      {diary ? (
        <Pressable onPress={() => router.push({ pathname: '/diary/[id]', params: { id: diary.id } })}>{content}</Pressable>
      ) : (
        content
      )}
    </Card>
  );
}

const styles = StyleSheet.create({
  summary: { fontSize: 14 },
  photoRow: { flexDirection: 'row', gap: 6, marginTop: Spacing.two },
  thumb: { flex: 1, aspectRatio: 1, borderRadius: Radius.sm },
  skeletonGap: { marginTop: 10 },
});
