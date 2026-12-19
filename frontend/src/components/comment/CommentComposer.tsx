import { useEffect, useState } from 'react';
import {
  Platform,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
  type NativeSyntheticEvent,
  type TextInputKeyPressEventData,
} from 'react-native';
import { AxiosError } from 'axios';

import { Radius, Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useCreateComment, useUpdateComment } from '@/api/comment';
import { useToastStore } from '@/store/toast';
import { activeMentionIds, applyMention, mentionQueryAt, type PickedMention } from '@/lib/comment';
import type { Comment, CommentTargetType, Mentionable } from '@/domain/comment';
import { MentionPopover } from './MentionPopover';

const BODY_MAX = 1000;

/** 422/404 오류를 토스트 문구로 바꾼다(W14). 그 밖은 서버 메시지 또는 기본 문구. */
function errorToastMessage(e: unknown): string {
  if (e instanceof AxiosError) {
    const status = e.response?.status;
    const reason = (e as AxiosError & { reason?: string }).reason;
    if (status === 422 && reason === 'COMMENT_RATE_LIMITED') return '잠깐 쉬었다가 다시 남겨 주세요.';
    if (status === 422 && reason === 'MENTION_NOT_ALLOWED') return '이 항목을 볼 수 없는 사람은 멘션할 수 없어요.';
    if (status === 404) return '이 항목을 볼 수 없거나 삭제됐어요.';
  }
  return e instanceof Error ? e.message : '코멘트를 보내지 못했습니다.';
}

/**
 * [W9·W11·W13·W14] 코멘트 입력창 — 화면/패널 아래에 고정은 호출부가 배치한다(이 컴포넌트는 내용만).
 * `mentionable`은 호출부가 대상마다 한 번만 조회해 넘긴다(W10).
 */
export function CommentComposer({
  targetType,
  targetId,
  mentionable,
  editingComment,
  onCancelEdit,
  onSent,
}: {
  targetType: CommentTargetType;
  targetId: number;
  mentionable: Mentionable[];
  /** 있으면 수정 모드(W13). */
  editingComment?: Comment | null;
  onCancelEdit?: () => void;
  /** 전송(작성/수정) 성공 후 호출 — 목록을 맨 아래로 스크롤하는 등. */
  onSent?: () => void;
}) {
  const theme = useTheme();
  const showToast = useToastStore((s) => s.showToast);
  const createMut = useCreateComment();
  const updateMut = useUpdateComment(editingComment?.id ?? -1, targetType, targetId);

  const [body, setBody] = useState('');
  const [cursor, setCursor] = useState(0);
  const [picked, setPicked] = useState<PickedMention[]>([]);

  useEffect(() => {
    if (editingComment) {
      setBody(editingComment.body);
      setCursor(editingComment.body.length);
      setPicked(editingComment.mentions.map((m) => ({ personId: m.personId, name: m.name })));
    } else {
      setBody('');
      setCursor(0);
      setPicked([]);
    }
  }, [editingComment]);

  const query = mentionQueryAt(body, cursor);
  const candidates = query == null ? [] : mentionable.filter((m) => m.name.startsWith(query));

  const pickMention = (m: Mentionable) => {
    const applied = applyMention(body, cursor, m.name);
    setBody(applied.text);
    setCursor(applied.cursor);
    setPicked((prev) => (prev.some((p) => p.personId === m.personId) ? prev : [...prev, { personId: m.personId, name: m.name }]));
  };

  const sending = createMut.isPending || updateMut.isPending;
  const canSend = body.trim().length > 0 && body.length <= BODY_MAX && !sending;

  const send = async () => {
    if (!canSend) return;
    const toSendBody = body;
    const toSendPicked = picked;
    const mentionPersonIds = activeMentionIds(toSendBody, toSendPicked);
    setBody('');
    setCursor(0);
    setPicked([]);
    try {
      if (editingComment) {
        await updateMut.mutateAsync({ body: toSendBody, mentionPersonIds });
        onCancelEdit?.();
      } else {
        await createMut.mutateAsync({ targetType, targetId, body: toSendBody, mentionPersonIds });
      }
      onSent?.();
    } catch (e) {
      setBody(toSendBody);
      setCursor(toSendBody.length);
      setPicked(toSendPicked);
      showToast({ message: errorToastMessage(e) });
    }
  };

  const handleKeyPress = (e: NativeSyntheticEvent<TextInputKeyPressEventData>) => {
    if (Platform.OS !== 'web') return;
    const native = e.nativeEvent as unknown as { key: string; shiftKey?: boolean };
    if (native.key === 'Enter' && !native.shiftKey) {
      e.preventDefault();
      void send();
    }
  };

  const pickedActive = picked.filter((p) => body.includes(`@${p.name}`));
  const captionBase =
    targetType === 'EVENT'
      ? '🏠 가족 모두가 볼 수 있어요'
      : mentionable.length > 0
        ? `🔒 ${mentionable.map((m) => m.name).join(' · ')} · 나만 볼 수 있어요`
        : '🔒 나만 볼 수 있어요';
  const caption =
    pickedActive.length > 0 ? `${captionBase} · ${pickedActive.map((p) => p.name).join(', ')}에게 알림이 가요` : captionBase;

  return (
    <View style={[styles.composer, { backgroundColor: theme.surface, borderTopColor: theme.grid }]}>
      {editingComment && (
        <View style={styles.editingRow}>
          <Text style={[styles.editingText, { color: theme.textSecondary }]}>코멘트 수정 중</Text>
          <Pressable onPress={onCancelEdit} hitSlop={8}>
            <Text style={[styles.cancelText, { color: theme.primaryInk }]}>취소</Text>
          </Pressable>
        </View>
      )}

      {candidates.length > 0 && (
        <View style={styles.popoverWrap}>
          <MentionPopover candidates={candidates} onPick={pickMention} />
        </View>
      )}

      <Text style={[styles.who, { color: theme.textSecondary }]} numberOfLines={1}>
        {caption}
      </Text>
      {body.length > 900 && <Text style={[styles.counter, { color: theme.textSecondary }]}>{body.length}/{BODY_MAX}</Text>}

      <View style={styles.row}>
        <TextInput
          value={body}
          onChangeText={setBody}
          onSelectionChange={(e) => setCursor(e.nativeEvent.selection.end)}
          onKeyPress={handleKeyPress}
          placeholder="코멘트 남기기… (@로 멘션)"
          placeholderTextColor={theme.textMuted}
          multiline
          style={[styles.input, { backgroundColor: theme.grid, color: theme.text }]}
        />
        <Pressable
          onPress={send}
          disabled={!canSend}
          accessibilityLabel="보내기"
          style={[styles.send, { backgroundColor: theme.primary }, !canSend && styles.sendDisabled]}>
          <Text style={styles.sendIcon}>↑</Text>
        </Pressable>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  composer: { borderTopWidth: 1, padding: Spacing.two, paddingHorizontal: Spacing.three },
  editingRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingBottom: 4 },
  editingText: { fontSize: 12 },
  cancelText: { fontSize: 12, fontWeight: '600' },
  popoverWrap: { marginBottom: Spacing.two },
  who: { fontSize: 12, paddingBottom: 6 },
  counter: { fontSize: 11, textAlign: 'right', paddingBottom: 4 },
  row: { flexDirection: 'row', alignItems: 'flex-end', gap: Spacing.two },
  input: { flex: 1, minHeight: 42, maxHeight: 120, borderRadius: Radius.pill + 1, paddingHorizontal: 16, paddingVertical: 10, fontSize: 15 },
  send: { width: 42, height: 42, borderRadius: 21, alignItems: 'center', justifyContent: 'center' },
  sendDisabled: { opacity: 0.4 },
  sendIcon: { color: '#fff', fontSize: 18, fontWeight: '700' },
});
