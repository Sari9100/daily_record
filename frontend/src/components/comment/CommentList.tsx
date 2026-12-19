import { useMemo, useState, type ReactNode } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { AxiosError } from 'axios';
import { Ionicons } from '@expo/vector-icons';

import { BottomSheetModal, EmptyState, ListRow } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useComments, useDeleteComment } from '@/api/comment';
import { useToastStore } from '@/store/toast';
import { confirmAsync } from '@/lib/confirm';
import type { Comment, CommentTargetType } from '@/domain/comment';
import { CommentItem } from './CommentItem';

/**
 * [W6·W13·W14] 코멘트 목록(오래된 순) — 비었으면 안내, 404면 같은 문구의 `EmptyState`,
 * 마지막 페이지가 꽉 찼으면 아래쪽에 "이후 코멘트 더 보기". `header`/`footer`는 호출부가 끼워 넣는다
 * (거래 요약 카드, 이벤트 안내 줄 등).
 */
export function CommentList({
  targetType,
  targetId,
  header,
  footer,
  onEdit,
}: {
  targetType: CommentTargetType;
  targetId: number;
  header?: ReactNode;
  footer?: ReactNode;
  onEdit: (comment: Comment) => void;
}) {
  const theme = useTheme();
  const showToast = useToastStore((s) => s.showToast);
  const q = useComments(targetType, targetId);
  const deleteMut = useDeleteComment(targetType, targetId);
  const [menuFor, setMenuFor] = useState<Comment | null>(null);

  const items = useMemo(() => q.data?.pages.flat() ?? [], [q.data]);

  const remove = async (c: Comment) => {
    setMenuFor(null);
    if (!(await confirmAsync('이 코멘트를 삭제할까요?'))) return;
    try {
      await deleteMut.mutateAsync(c.id);
    } catch (e) {
      showToast({ message: e instanceof Error ? e.message : '코멘트를 삭제하지 못했습니다.' });
    }
  };

  if (q.isLoading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator />
      </View>
    );
  }

  if (q.isError) {
    const status = q.error instanceof AxiosError ? q.error.response?.status : undefined;
    return <EmptyState text={status === 404 ? '이 항목을 볼 수 없거나 삭제됐어요.' : '코멘트를 불러오지 못했습니다.'} />;
  }

  return (
    <View>
      {header}
      {items.length === 0 ? (
        <EmptyState text="아직 코멘트가 없어요. 첫 코멘트를 남겨 보세요." />
      ) : (
        items.map((c, i) => (
          <View key={c.id} style={i > 0 ? [styles.sep, { borderColor: theme.grid }] : undefined}>
            <CommentItem comment={c} onMenu={c.canEdit || c.canDelete ? () => setMenuFor(c) : undefined} />
          </View>
        ))
      )}
      {q.hasNextPage && (
        <Pressable onPress={() => q.fetchNextPage()} style={styles.more} disabled={q.isFetchingNextPage}>
          {q.isFetchingNextPage ? <ActivityIndicator /> : <Text style={{ color: theme.primaryInk }}>이후 코멘트 더 보기</Text>}
        </Pressable>
      )}
      {footer}

      <BottomSheetModal visible={menuFor != null} onClose={() => setMenuFor(null)} title="코멘트">
        {menuFor?.canEdit && (
          <ListRow
            title="수정"
            leading={<Ionicons name="pencil-outline" size={18} color={theme.textSecondary} />}
            onPress={() => {
              onEdit(menuFor);
              setMenuFor(null);
            }}
          />
        )}
        {menuFor?.canDelete && (
          <ListRow
            title="삭제"
            leading={<Ionicons name="trash-outline" size={18} color={theme.danger} />}
            onPress={() => menuFor && remove(menuFor)}
          />
        )}
      </BottomSheetModal>
    </View>
  );
}

const styles = StyleSheet.create({
  center: { paddingVertical: Spacing.four, alignItems: 'center' },
  sep: { borderTopWidth: 1 },
  more: { paddingVertical: Spacing.three, alignItems: 'center' },
});
