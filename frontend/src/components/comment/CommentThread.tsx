import { useRef, useState, type ReactNode } from 'react';
import { KeyboardAvoidingView, Platform, ScrollView, StyleSheet } from 'react-native';

import { Spacing } from '@/constants/theme';
import { useCommentMentionable } from '@/api/comment';
import type { Comment, CommentTargetType } from '@/domain/comment';
import { CommentComposer } from './CommentComposer';
import { CommentList } from './CommentList';

/**
 * [W1] 거래·일정·기록 코멘트 탭 공용 — 목록(헤더 포함) + 아래 고정 입력창. 이벤트 코멘트 탭은 레이아웃이
 * 달라(§2.4) `CommentList`·`CommentComposer`를 따로 쓴다.
 */
export function CommentThread({
  targetType,
  targetId,
  header,
  footer,
}: {
  targetType: CommentTargetType;
  targetId: number;
  header?: ReactNode;
  footer?: ReactNode;
}) {
  const scrollRef = useRef<ScrollView>(null);
  const [editingComment, setEditingComment] = useState<Comment | null>(null);
  const mentionableQ = useCommentMentionable(targetType, targetId);

  return (
    <KeyboardAvoidingView style={styles.flex} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
      <ScrollView ref={scrollRef} contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
        <CommentList targetType={targetType} targetId={targetId} header={header} footer={footer} onEdit={setEditingComment} />
      </ScrollView>
      <CommentComposer
        targetType={targetType}
        targetId={targetId}
        mentionable={mentionableQ.data ?? []}
        editingComment={editingComment}
        onCancelEdit={() => setEditingComment(null)}
        onSent={() => {
          setEditingComment(null);
          requestAnimationFrame(() => scrollRef.current?.scrollToEnd({ animated: true }));
        }}
      />
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  scroll: { padding: Spacing.three, paddingBottom: Spacing.four, flexGrow: 1 },
});
