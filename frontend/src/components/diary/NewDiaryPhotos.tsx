import { Image, Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { FieldLabel } from '@/components/form/FieldLabel';
import { Radius } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';

export const MAX_NEW_DIARY_PHOTOS = 30;

/** 고르는 중인 사진 1장(아직 업로드 전) — 미리보기는 `URL.createObjectURL`. */
export type PickedPhoto = { file: File; previewUrl: string; takenAt: string | null };

export type UploadState = { status: 'idle' | 'uploading' | 'done' | 'failed'; progress: number };

/**
 * [P12·P15, §2.1] 새 기록의 "사진 먼저" 격자(3열, 목업 `.up-grid`/`.up`). 두 단계를 한 컴포넌트가
 * 그린다 — `uploadStates`가 없으면 고르는 중(✕로 빼기 + "＋ 사진" 칸), 있으면 저장 뒤 업로드 상태
 * (칸마다 진행률 `.ov`/`.prog`, 실패 `.ov.fail` + 다시 시도). 네이티브는 격자 대신 안내 한 줄(P12).
 */
export function NewDiaryPhotos({
  photos,
  onAdd,
  onRemove,
  uploadStates,
  onRetry,
}: {
  photos: PickedPhoto[];
  /** 피킹 단계 — "＋ 사진" 칸. */
  onAdd?: () => void;
  /** 피킹 단계 — 칸의 ✕. */
  onRemove?: (index: number) => void;
  /** 있으면 업로드 단계로 그린다(진행률/실패 오버레이, ✕·＋ 칸 없음). */
  uploadStates?: UploadState[];
  /** 업로드 단계 — 실패 칸 다시 시도. */
  onRetry?: (index: number) => void;
}) {
  const theme = useTheme();

  if (Platform.OS !== 'web') {
    return (
      <View>
        <FieldLabel>사진</FieldLabel>
        <Text style={[styles.nativeNote, { color: theme.textMuted }]}>사진은 저장한 뒤 웹에서 추가할 수 있어요</Text>
      </View>
    );
  }

  const isUploading = !!uploadStates;

  return (
    <View>
      <FieldLabel>{photos.length > 0 ? `사진 ${photos.length}장` : '사진'}</FieldLabel>
      <View style={styles.grid}>
        {photos.map((p, i) => {
          const state = uploadStates?.[i];
          return (
            <View key={i} style={[styles.cell, { backgroundColor: theme.grid }]}>
              <Image source={{ uri: p.previewUrl }} style={styles.image} resizeMode="cover" />

              {!isUploading && onRemove && (
                <Pressable style={[styles.removeBadge, { backgroundColor: theme.danger }]} hitSlop={6} onPress={() => onRemove(i)}>
                  <Ionicons name="close" size={14} color="#fff" />
                </Pressable>
              )}

              {state?.status === 'uploading' && (
                <View style={styles.overlay}>
                  <Text style={styles.overlayText}>올리는 중</Text>
                  <View style={styles.progressTrack}>
                    <View style={[styles.progressFill, { width: `${Math.round(state.progress * 100)}%` }]} />
                  </View>
                </View>
              )}

              {state?.status === 'failed' && (
                <Pressable style={[styles.overlay, styles.overlayFail]} onPress={() => onRetry?.(i)}>
                  <Text style={styles.overlayText}>업로드 실패</Text>
                  <Text style={[styles.overlayText, styles.retryText]}>다시 시도</Text>
                </Pressable>
              )}
            </View>
          );
        })}

        {!isUploading && onAdd && photos.length < MAX_NEW_DIARY_PHOTOS && (
          <Pressable style={[styles.cell, styles.addCell, { borderColor: theme.border }]} onPress={onAdd}>
            <Ionicons name="add" size={26} color={theme.primaryInk} />
            <Text style={[styles.addLabel, { color: theme.primaryInk }]}>사진</Text>
          </Pressable>
        )}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  nativeNote: { fontSize: 13 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginTop: 6 },
  cell: { width: '31%', aspectRatio: 1, borderRadius: Radius.sm, overflow: 'hidden', position: 'relative' },
  image: { width: '100%', height: '100%' },
  addCell: { alignItems: 'center', justifyContent: 'center', borderWidth: 1, borderStyle: 'dashed', gap: 2 },
  addLabel: { fontSize: 11, fontWeight: '600' },
  removeBadge: {
    position: 'absolute',
    top: 4,
    right: 4,
    width: 20,
    height: 20,
    borderRadius: 10,
    alignItems: 'center',
    justifyContent: 'center',
  },
  overlay: {
    position: 'absolute',
    top: 0,
    left: 0,
    right: 0,
    bottom: 0,
    backgroundColor: 'rgba(0,0,0,0.5)',
    alignItems: 'center',
    justifyContent: 'center',
    padding: 4,
    gap: 4,
  },
  overlayFail: { backgroundColor: 'rgba(150,30,25,0.85)' },
  overlayText: { color: '#fff', fontSize: 11, textAlign: 'center' },
  retryText: { fontWeight: '700' },
  progressTrack: { width: '70%', height: 4, borderRadius: 2, backgroundColor: 'rgba(255,255,255,0.35)' },
  progressFill: { height: 4, borderRadius: 2, backgroundColor: '#fff' },
});
