import { useEffect, useMemo, useState } from 'react';
import { Image, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { BottomSheetModal, Button, EmptyState } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useTimeline } from '@/api/timeline';
import { mediaUrl } from '@/domain/config';
import type { TimelineItem } from '@/domain/types';

/**
 * [architecture/60 P6] 같은 이벤트에 이미 올라간 사진 중 골라 지금 이 기록에도 첨부(다대다가
 * 아니라 복제 행 모델 — `attachEventPhoto`가 서버에서 처리). 새 API 없이 `useTimeline({collectionId})`
 * 를 재사용해 `PHOTO` 타입만 추린다(§1 — `TimelineItem.id`는 PHOTO일 때 실제 Photo.id 그대로).
 *
 * `excludeIds`에 든 photoId는 "이미 추가됨"으로 표시하고 선택할 수 없게 한다(가벼운 눈가림 —
 * 완전한 중복 판정은 서버 `attachToDiary`가 멱등으로 한다). 호출부가 즉시 서버에 붙이는지
 * (기존 일기 편집) 로컬에 쌓아두는지(새 일기 작성)는 모른다 — `onConfirm`에 선택된 id만 넘긴다.
 */
export function EventPhotoPicker({
  visible,
  onClose,
  collectionId,
  excludeIds,
  remainingSlots,
  onConfirm,
}: {
  visible: boolean;
  onClose: () => void;
  collectionId: number;
  /** 이미 이 기록에 붙어있는(또는 이번 세션에 이미 고른) photoId — 선택 불가, "추가됨" 표시. */
  excludeIds: Set<number>;
  /** 남은 선택 가능 장수(기존 사진 수 + 신규 업로드와 합산한 30장 상한에서 호출부가 계산). */
  remainingSlots: number;
  onConfirm: (photoIds: number[]) => void;
}) {
  const theme = useTheme();
  const timelineQ = useTimeline({ collectionId });
  const [selected, setSelected] = useState<Set<number>>(new Set());

  useEffect(() => {
    if (visible) setSelected(new Set());
  }, [visible]);

  const photos = useMemo(
    () =>
      (timelineQ.data?.days ?? [])
        .flatMap((d) => d.items)
        .filter((i): i is TimelineItem & { thumbnailUrl: string } => i.type === 'PHOTO' && !!i.thumbnailUrl),
    [timelineQ.data],
  );

  /** [architecture/64 P4] 기록 제목 — 같은 timeline 응답의 DIARY 항목에서 구한다(새 API 호출 없음). */
  const diaryTitles = useMemo(() => {
    const map = new Map<number, string | null>();
    for (const item of (timelineQ.data?.days ?? []).flatMap((d) => d.items)) {
      if (item.type === 'DIARY') map.set(item.id, item.title);
    }
    return map;
  }, [timelineQ.data]);

  /** [architecture/64 P1~P3] diaryId 기준 섹션 — "기록 없음"이 항상 맨 위, 나머지는 타임라인 등장
   * 순서(날짜순) 그대로. `photos`가 이미 순서를 갖고 있으므로 안정 정렬로 null만 앞으로 옮긴다. */
  const sections = useMemo(() => {
    const order: (number | null)[] = [];
    const buckets = new Map<number | null, typeof photos>();
    for (const p of photos) {
      const key = p.diaryId ?? null;
      if (!buckets.has(key)) {
        buckets.set(key, []);
        order.push(key);
      }
      buckets.get(key)!.push(p);
    }
    return order
      .sort((a, b) => Number(a !== null) - Number(b !== null))
      .map((key) => {
        const items = buckets.get(key)!;
        const label =
          key == null
            ? `기록 없음 · 사진 ${items.length}장`
            : `"${diaryTitles.get(key) ?? '비공개'}" · 사진 ${items.length}장`;
        return { key: String(key ?? 'none'), label, photos: items };
      });
  }, [photos, diaryTitles]);

  const toggle = (id: number) => {
    if (excludeIds.has(id)) return;
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) {
        next.delete(id);
      } else {
        if (next.size >= remainingSlots) return prev;
        next.add(id);
      }
      return next;
    });
  };

  const confirm = () => {
    onConfirm([...selected]);
    onClose();
  };

  return (
    <BottomSheetModal visible={visible} onClose={onClose} title="이벤트 사진에서 선택">
      {photos.length === 0 ? (
        <EmptyState text="이 이벤트에 사진이 없어요." />
      ) : (
        <ScrollView style={styles.scroll}>
          {sections.map((section) => (
            <View key={section.key} style={styles.section}>
              <Text style={[styles.sectionLabel, { color: theme.textSecondary }]}>{section.label}</Text>
              <View style={styles.grid}>
                {section.photos.map((p) => {
                  const added = excludeIds.has(p.id);
                  const checked = added || selected.has(p.id);
                  return (
                    <Pressable key={p.id} style={styles.cell} onPress={() => toggle(p.id)} disabled={added}>
                      <Image source={{ uri: mediaUrl(p.thumbnailUrl) }} style={[styles.thumb, { backgroundColor: theme.grid }]} resizeMode="cover" />
                      {added && (
                        <View style={[styles.addedBadge, { backgroundColor: theme.surface }]}>
                          <Text style={[styles.addedText, { color: theme.textSecondary }]}>추가됨</Text>
                        </View>
                      )}
                      <View style={styles.checkBadge}>
                        <Ionicons
                          name={checked ? 'checkmark-circle' : 'ellipse-outline'}
                          size={22}
                          color={checked ? theme.primary : '#fff'}
                        />
                      </View>
                    </Pressable>
                  );
                })}
              </View>
            </View>
          ))}
        </ScrollView>
      )}
      <View style={styles.footer}>
        <Text style={[styles.count, { color: theme.textSecondary }]}>{selected.size}장 선택</Text>
        <Button label="추가" onPress={confirm} disabled={selected.size === 0} />
      </View>
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  scroll: { maxHeight: 440 },
  section: { marginBottom: Spacing.two },
  sectionLabel: { fontSize: 12, fontWeight: '600', marginBottom: 4 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, paddingVertical: Spacing.two },
  cell: { width: 84, height: 84, borderRadius: Radius.sm, overflow: 'hidden', position: 'relative' },
  thumb: { width: '100%', height: '100%' },
  checkBadge: { position: 'absolute', top: 4, right: 4 },
  addedBadge: { position: 'absolute', bottom: 4, left: 4, paddingHorizontal: 6, paddingVertical: 2, borderRadius: 6 },
  addedText: { fontSize: 10, fontWeight: '600' },
  footer: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginTop: Spacing.three },
  count: { fontSize: 13 },
});
