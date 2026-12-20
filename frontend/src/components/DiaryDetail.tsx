import { Image, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';

import { Button } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { VISIBILITY_LABEL } from '@/constants/terms';
import { useTheme } from '@/hooks/use-theme';
import { mediaUrl } from '@/domain/config';
import { usePhotoViewerStore } from '@/store/photoViewer';
import type { Diary } from '@/domain/diary';

/** 기록 읽기 전용 보기 — 기록 목록에서 카드를 탭하면 먼저 이 화면이 뜨고, "수정" 버튼으로 편집 화면(DiaryForm)으로 전환. */
export function DiaryDetail({
  diary,
  onEdit,
  onDelete,
  deleting,
}: {
  diary: Diary;
  onEdit: () => void;
  onDelete: () => void;
  deleting?: boolean;
}) {
  const theme = useTheme();
  const openViewer = usePhotoViewerStore((s) => s.open);
  // [UX-D V4 ②] 기록 상세 사진 → 그 기록의 사진들(순서 그대로)을 뷰어로 넘겨 본다.
  const viewerPhotos = diary.photos
    .filter((p): p is typeof p & { url: string } => !!p.url)
    .map((p) => ({ id: p.id, url: p.url, takenAt: p.takenAt }));

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <View style={styles.headRow}>
        <Text style={[styles.date, { color: theme.textSecondary }]}>{diary.recordedOn}</Text>
        <View style={[styles.badge, { backgroundColor: theme.primarySurface }]}>
          <Text style={[styles.badgeText, { color: theme.primaryInk }]}>{VISIBILITY_LABEL[diary.visibility]}</Text>
        </View>
      </View>

      {diary.title ? <Text style={[styles.title, { color: theme.text }]}>{diary.title}</Text> : null}

      <Text style={[styles.content, { color: theme.text }]}>{diary.content}</Text>

      {diary.photos.length > 0 && (
        <View style={styles.photoGrid}>
          {diary.photos.map((p, i) =>
            p.url ? (
              <Pressable
                key={p.id}
                onPress={() => {
                  const index = viewerPhotos.findIndex((vp) => vp.id === p.id);
                  openViewer(viewerPhotos, index === -1 ? i : index, { type: 'diary' });
                }}>
                <Image source={{ uri: mediaUrl(p.url) }} style={[styles.photo, { backgroundColor: theme.surfaceMuted }]} resizeMode="cover" />
              </Pressable>
            ) : null,
          )}
        </View>
      )}

      {diary.tags.length > 0 && (
        <View style={styles.tagRow}>
          {diary.tags.map((t) => (
            <Text key={t} style={[styles.tag, { color: theme.textSecondary, borderColor: theme.border }]}>
              {t}
            </Text>
          ))}
        </View>
      )}

      <View style={styles.actions}>
        <Button label="수정" onPress={onEdit} style={styles.flexBtn} />
        <Button label="삭제" variant="danger" onPress={onDelete} loading={deleting} disabled={deleting} style={styles.flexBtn} />
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: { padding: Spacing.three, gap: Spacing.three },
  headRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  date: { fontSize: 13 },
  badge: { paddingHorizontal: 10, paddingVertical: 4, borderRadius: Radius.pill },
  badgeText: { fontSize: 12, fontWeight: '600' },
  title: { fontSize: 22, fontWeight: '700' },
  content: { fontSize: 16, lineHeight: 24 },
  photoGrid: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.two },
  photo: { width: 110, height: 110, borderRadius: Radius.sm },
  tagRow: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.two },
  tag: { fontSize: 12, borderWidth: 1, borderRadius: Radius.pill, paddingHorizontal: 10, paddingVertical: 4 },
  actions: { flexDirection: 'row', gap: Spacing.three, marginTop: Spacing.two },
  flexBtn: { flex: 1 },
});
