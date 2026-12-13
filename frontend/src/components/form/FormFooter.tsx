import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Button } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';

/**
 * 저장 고정 줄(P3, 목업 `.fab-bottom`) — 스크롤 밖 아래에 고정한다. 삭제가 있으면 저장 왼쪽의
 * 텍스트 버튼으로 둔다(실행 세션이 고른 모양, §2.2 비고).
 */
export function FormFooter({
  submitLabel,
  onSubmit,
  submitting,
  onDelete,
  deleting,
}: {
  submitLabel: string;
  onSubmit: () => void;
  submitting: boolean;
  onDelete?: () => void;
  deleting?: boolean;
}) {
  const theme = useTheme();
  return (
    <View style={[styles.footer, { backgroundColor: theme.surface, borderTopColor: theme.grid }]}>
      {onDelete && (
        <Pressable onPress={onDelete} disabled={deleting} hitSlop={8} style={styles.deleteBtn}>
          <Text style={{ color: theme.danger, fontSize: 15, fontWeight: '600' }}>삭제</Text>
        </Pressable>
      )}
      <Button label={submitLabel} onPress={onSubmit} loading={submitting} disabled={submitting} style={styles.saveBtn} />
    </View>
  );
}

const styles = StyleSheet.create({
  footer: { flexDirection: 'row', alignItems: 'center', gap: Spacing.three, padding: Spacing.three, borderTopWidth: 1 },
  deleteBtn: { paddingHorizontal: 4 },
  saveBtn: { flex: 1 },
});
