import { useEffect, useRef, useState } from 'react';
import { Modal, Platform, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';

import { CommentComposer } from '@/components/comment/CommentComposer';
import { CommentList } from '@/components/comment/CommentList';
import { Radius, Spacing } from '@/constants/theme';
import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useCommentMentionable } from '@/api/comment';
import type { Comment } from '@/domain/comment';
import { EventDetailBody, type EventDetailBodyHandle } from './EventDetailBody';

/**
 * [architecture/65 P2] 데스크톱/와이드 전용 "크게 보기" 모달 — `EventsScreen.tsx`의 사이드 패널
 * 확대 버튼 하나만 이 모달을 연다(호출부 한 곳, 전역 스토어 불필요). `PhotoViewer.tsx`와 같은
 * 컨벤션: 배경을 눌러도 안 닫히고, X·Esc(웹)·`onRequestClose`(Android 뒤로가기)로만 닫는다.
 *
 * 좌측은 기존 `EventDetailBody`를 그대로 재사용한다(`hideCommentsTab`으로 COMMENTS 탭을 숨김 —
 * 코멘트는 우측 상시 패널에 따로 있으므로 탭에 또 넣으면 중복). 우측 고정 300px 패널은
 * `EventDetailBody`의 기존 COMMENTS 탭이 쓰던 것과 같은 `CommentList`+`CommentComposer` 호출부를
 * 그대로 복제한다.
 */
export function EventDetailModal({ id, onClose }: { id: number; onClose: () => void }) {
  const theme = useTheme();
  const breakpoint = useBreakpoint();
  const width = breakpoint === 'wide' ? 1100 : 960;
  const mentionableQ = useCommentMentionable('EVENT', id);
  const [editingComment, setEditingComment] = useState<Comment | null>(null);
  const bodyRef = useRef<EventDetailBodyHandle>(null);

  // [PhotoViewer.tsx:66-75와 동일한 컨벤션] 웹에서 Esc로 닫기.
  useEffect(() => {
    if (Platform.OS !== 'web' || typeof window === 'undefined') return undefined;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [onClose]);

  return (
    // [F2와 동일] 배경을 눌러도 닫히지 않는다 — 닫기는 X·Esc·onRequestClose(Android 뒤로가기)로만.
    <Modal visible transparent animationType="fade" onRequestClose={onClose} statusBarTranslucent>
      <View style={styles.backdrop}>
        <View style={[styles.card, { width, backgroundColor: theme.surface }]}>
          <View style={[styles.header, { borderBottomColor: theme.grid }]}>
            <Text style={[styles.headerTitle, { color: theme.text }]}>이벤트</Text>
            <View style={styles.headerActions}>
              <Pressable hitSlop={8} onPress={() => bodyRef.current?.openMenu()} accessibilityLabel="이벤트 메뉴">
                <Ionicons name="ellipsis-horizontal" size={20} color={theme.text} />
              </Pressable>
              <Pressable hitSlop={8} onPress={onClose} accessibilityLabel="닫기">
                <Ionicons name="close" size={22} color={theme.text} />
              </Pressable>
            </View>
          </View>
          <View style={styles.body}>
            <View style={styles.left}>
              <EventDetailBody ref={bodyRef} id={id} onClose={onClose} hideCommentsTab coverHeight={220} />
            </View>
            <View style={[styles.right, { borderLeftColor: theme.grid }]}>
              <ScrollView style={styles.rightScroll} contentContainerStyle={styles.rightScrollContent}>
                <CommentList targetType="EVENT" targetId={id} onEdit={setEditingComment} />
              </ScrollView>
              <CommentComposer
                targetType="EVENT"
                targetId={id}
                mentionable={mentionableQ.data ?? []}
                editingComment={editingComment}
                onCancelEdit={() => setEditingComment(null)}
                onSent={() => setEditingComment(null)}
              />
            </View>
          </View>
        </View>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: { flex: 1, backgroundColor: 'rgba(0,0,0,0.5)', alignItems: 'center', justifyContent: 'center' },
  card: { height: '90%', borderRadius: Radius.lg, overflow: 'hidden' },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: Spacing.three,
    paddingVertical: Spacing.two,
    borderBottomWidth: 1,
  },
  headerTitle: { fontSize: 16, fontWeight: '700' },
  headerActions: { flexDirection: 'row', alignItems: 'center', gap: Spacing.three },
  body: { flex: 1, flexDirection: 'row' },
  left: { flex: 1, minWidth: 0 },
  right: { width: 300, borderLeftWidth: 1 },
  rightScroll: { flex: 1 },
  rightScrollContent: { padding: Spacing.three },
});
