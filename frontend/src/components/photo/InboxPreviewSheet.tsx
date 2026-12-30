import { useState } from 'react';
import { ActivityIndicator, Image, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { BottomSheetModal, Button, EmptyState } from '@/components/ui';
import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useDeleteInboxFile, useImportInbox, useInboxFiles, type ImportInboxResult } from '@/api/photo';
import { mediaUrl } from '@/domain/config';

/**
 * [architecture/64 후속] "SD카드 사진 가져오기"를 누르면 바로 등록하지 않고, inbox 폴더 내용을
 * 먼저 보여준다 — 가져오지 않을 사진을 체크해서 폴더에서 바로 지울 수 있게(DB 행은 안 만듦) 하기
 * 위함(사용자 요청). "가져오기"는 그 시점에 inbox에 남아있는 파일 전부를 기존 import-inbox로 등록.
 */
export function InboxPreviewSheet({
  visible,
  onClose,
  onImported,
}: {
  visible: boolean;
  onClose: () => void;
  onImported: (result: ImportInboxResult) => void;
}) {
  const theme = useTheme();
  const filesQ = useInboxFiles(visible);
  const deleteMut = useDeleteInboxFile();
  const importMut = useImportInbox();

  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [deleting, setDeleting] = useState(false);

  const close = () => {
    setSelected(new Set());
    onClose();
  };

  const files = filesQ.data ?? [];

  const toggle = (filename: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(filename)) next.delete(filename);
      else next.add(filename);
      return next;
    });
  };

  const deleteSelected = async () => {
    const names = [...selected];
    setDeleting(true);
    for (const name of names) {
      try {
        await deleteMut.mutateAsync(name);
      } catch {
        // 개별 실패는 무시 — 목록을 다시 보면 지워지지 않은 파일이 그대로 남아있다.
      }
    }
    setDeleting(false);
    setSelected(new Set());
  };

  const runImport = async () => {
    try {
      const result = await importMut.mutateAsync();
      onImported(result);
      close();
    } catch {
      // 실패해도 시트는 열어둔 채로 둔다 — 사용자가 다시 시도할 수 있게.
    }
  };

  return (
    <BottomSheetModal visible={visible} onClose={close} title="SD카드 사진 가져오기">
      <Text style={[styles.hint, { color: theme.textSecondary }]}>
        inbox 폴더에 넣어둔 사진이에요. 가져오지 않을 사진은 선택해서 폴더에서 바로 지울 수 있어요.
      </Text>

      {filesQ.isLoading ? (
        <ActivityIndicator style={styles.loading} />
      ) : files.length === 0 ? (
        <EmptyState text="inbox 폴더가 비어있어요." />
      ) : (
        <ScrollView style={styles.scroll}>
          <View style={styles.grid}>
            {files.map((f) => {
              const checked = selected.has(f.filename);
              return (
                <Pressable key={f.filename} style={styles.cell} onPress={() => toggle(f.filename)}>
                  {f.supported ? (
                    <Image
                      source={{ uri: mediaUrl(f.url) }}
                      style={[styles.thumb, { backgroundColor: theme.grid }]}
                      resizeMode="cover"
                    />
                  ) : (
                    <View style={[styles.thumb, styles.unsupported, { backgroundColor: theme.grid }]}>
                      <Text style={[styles.unsupportedText, { color: theme.textMuted }]} numberOfLines={2}>
                        {f.filename}
                      </Text>
                    </View>
                  )}
                  <View style={styles.checkBadge}>
                    <Ionicons
                      name={checked ? 'checkmark-circle' : 'ellipse-outline'}
                      size={22}
                      color={checked ? theme.danger : '#fff'}
                    />
                  </View>
                </Pressable>
              );
            })}
          </View>
        </ScrollView>
      )}

      <View style={styles.footer}>
        <Button
          label={selected.size > 0 ? `선택 삭제 (${selected.size})` : '선택 삭제'}
          variant="outline"
          onPress={deleteSelected}
          disabled={selected.size === 0 || deleting}
          loading={deleting}
          style={styles.flexBtn}
        />
        <Button
          label={`가져오기 (${files.length}장)`}
          onPress={runImport}
          disabled={importMut.isPending || files.length === 0}
          loading={importMut.isPending}
          style={styles.flexBtn}
        />
      </View>
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  hint: { fontSize: 13, marginBottom: Spacing.two },
  loading: { marginVertical: Spacing.four },
  scroll: { maxHeight: 360 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, paddingVertical: Spacing.two },
  cell: { width: 84, height: 84, borderRadius: Radius.sm, overflow: 'hidden', position: 'relative' },
  thumb: { width: '100%', height: '100%' },
  unsupported: { alignItems: 'center', justifyContent: 'center', padding: 4 },
  unsupportedText: { fontSize: 10, textAlign: 'center' },
  checkBadge: { position: 'absolute', top: 4, right: 4 },
  footer: { flexDirection: 'row', gap: Spacing.two, marginTop: Spacing.three },
  flexBtn: { flex: 1 },
});
