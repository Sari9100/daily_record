import { useMemo } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { useRouter } from 'expo-router';
import { isToday, isYesterday, parseISO } from 'date-fns';

import { EmptyState } from '@/components/ui/EmptyState';
import { MemberAvatar } from '@/components/ui/MemberAvatar';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useMarkRead, useNotifications } from '@/api/notification';
import { timeText } from '@/lib/historyFormat';
import type { AppNotification, NotificationType } from '@/domain/notification';

/** [UX-7] 날짜 묶음 제목 — 오늘 / 어제 / 이전 3단뿐(개별 날짜별이 아니다). */
function dayBucket(iso: string): string {
  const d = parseISO(iso);
  if (isToday(d)) return '오늘';
  if (isYesterday(d)) return '어제';
  return '이전';
}

/** [UX-7 U5] 모바일 화면의 링크 문구(팝오버는 showLinks=false라 그리지 않는다). */
function linkLabel(type: NotificationType): string {
  switch (type) {
    case 'SHARED_ACCOUNT_SPEND':
      return '보기 ›';
    case 'LIMIT_NEAR':
    case 'LIMIT_EXCEEDED':
      return '한도 보기 ›';
    case 'TX_EDITED_BY_OWNER':
    case 'TX_DELETED_BY_OWNER':
      return '변경 내역 ›';
    case 'GRANT_CHANGED':
      return '계좌 보기 ›';
    case 'COMMENT_ADDED':
    case 'COMMENT_MENTION':
      return '코멘트 보기 ›';
  }
}

type Group = { label: string; items: AppNotification[] };

function groupByDay(items: AppNotification[]): Group[] {
  const groups: Group[] = [];
  for (const item of items) {
    const label = dayBucket(item.createdAt);
    const last = groups[groups.length - 1];
    if (last && last.label === label) {
      last.items.push(item);
    } else {
      groups.push({ label, items: [item] });
    }
  }
  return groups;
}

/**
 * [N18, UX-7 U5·U6·U14] 공용 알림 목록(모바일 화면·태블릿/데스크톱 팝오버가 함께 쓴다). 날짜 묶음(오늘/
 * 어제/이전) 카드, 행 = 읽지 않음 점 + 아바타 + 굵은 이름(문장이 그 이름으로 시작할 때만) + 문장 + 작은
 * 회색 줄(시각 · 세부) + (showLinks면) 링크 줄. 누르면 읽음 처리 후 이동 — 거래 사용은 `/transaction/[id]`,
 * 소유자 수정·삭제(S6 H16 — 수정도 UX-7 U5에서 상세 대신 변경 내역으로 바뀌었다. 수정된 거래라도 상세
 * 화면엔 바뀐 값만 보여 "무엇이 바뀌었는지"가 안 보이기 때문)는 `/ledger-history`, 그 외(한도·공유)는
 * `/ledger?seg=accounts`.
 */
export function NotificationList({ onNavigated, showLinks }: { onNavigated?: () => void; showLinks: boolean }) {
  const theme = useTheme();
  const router = useRouter();
  const markRead = useMarkRead();
  const q = useNotifications();

  const items = useMemo(() => q.data?.pages.flat() ?? [], [q.data]);
  const groups = useMemo(() => groupByDay(items), [items]);

  // [UX-9 W18] 코멘트 알림 2종 — targetId가 없으면 이동하지 않고 읽음만(호출부가 이미 markRead 처리).
  // 기존 6종의 분기(아래)는 그대로 둔다.
  const go = (n: AppNotification) => {
    if (n.type === 'COMMENT_ADDED' || n.type === 'COMMENT_MENTION') {
      if (n.targetId == null || n.targetType == null) return;
      if (n.targetType === 'TRANSACTION') router.push({ pathname: '/transaction/[id]', params: { id: n.targetId, tab: 'comments' } });
      else if (n.targetType === 'SCHEDULE') router.push({ pathname: '/schedule/[id]', params: { id: n.targetId, tab: 'comments' } });
      else if (n.targetType === 'DIARY') router.push({ pathname: '/diary/[id]', params: { id: n.targetId, tab: 'comments' } });
      else router.push({ pathname: '/collection/[id]', params: { id: n.targetId, tab: 'comments' } });
      return;
    }
    if (n.type === 'TX_EDITED_BY_OWNER' || n.type === 'TX_DELETED_BY_OWNER') {
      router.push('/ledger-history' as never);
    } else if (n.type === 'LIMIT_NEAR' || n.type === 'LIMIT_EXCEEDED' || n.type === 'GRANT_CHANGED') {
      router.push('/ledger?seg=accounts');
    } else if (n.transactionId != null) {
      router.push({ pathname: '/transaction/[id]', params: { id: n.transactionId } });
    } else {
      router.push('/ledger?seg=accounts');
    }
  };

  const openItem = async (n: AppNotification) => {
    if (!n.read) await markRead.mutateAsync(n.id);
    onNavigated?.();
    go(n);
  };

  if (q.isLoading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator />
      </View>
    );
  }

  if (items.length === 0) {
    return <EmptyState text="새 알림이 없어요" />;
  }

  return (
    <ScrollView style={styles.scroll} contentContainerStyle={styles.content}>
      {groups.map((group) => (
        <View key={group.label} style={styles.dayBlock}>
          <Text style={[styles.dayLabel, { color: theme.textSecondary }]}>{group.label}</Text>
          <View style={[styles.group, { backgroundColor: theme.surface, borderColor: theme.ring }]}>
            {group.items.map((item, i) => (
              <View key={item.id} style={[i > 0 && styles.rowSep, i > 0 && { borderColor: theme.grid }]}>
                <Pressable onPress={() => openItem(item)} style={styles.row}>
                  <View style={[styles.dot, { backgroundColor: item.read ? 'transparent' : theme.primary }]} />
                  {item.actorPersonId != null && <MemberAvatar personId={item.actorPersonId} size="sm" />}
                  <View style={styles.rowBody}>
                    <MessageLine item={item} color={theme.text} />
                    <Text style={[styles.time, { color: theme.textMuted }]}>
                      {timeText(item.createdAt)}
                      {item.detail ? ` · ${item.detail}` : ''}
                    </Text>
                    {showLinks && (
                      <Text style={[styles.link, { color: theme.primaryInk }]}>{linkLabel(item.type)}</Text>
                    )}
                  </View>
                </Pressable>
              </View>
            ))}
          </View>
        </View>
      ))}
      {q.hasNextPage && (
        <Pressable onPress={() => q.fetchNextPage()} style={styles.more} disabled={q.isFetchingNextPage}>
          {q.isFetchingNextPage ? <ActivityIndicator /> : <Text style={{ color: theme.primaryInk }}>더 보기</Text>}
        </Pressable>
      )}
    </ScrollView>
  );
}

/** [UX-7 U6] actorName이 있고 message가 그 이름으로 시작할 때만 그 부분을 굵게 한다. */
function MessageLine({ item, color }: { item: AppNotification; color: string }) {
  if (item.actorName && item.message.startsWith(item.actorName)) {
    return (
      <Text style={[styles.message, { color }]}>
        <Text style={styles.bold}>{item.actorName}</Text>
        {item.message.slice(item.actorName.length)}
      </Text>
    );
  }
  return <Text style={[styles.message, { color }]}>{item.message}</Text>;
}

const styles = StyleSheet.create({
  center: { padding: Spacing.four, alignItems: 'center' },
  scroll: { flex: 1 },
  content: { padding: Spacing.three, paddingTop: Spacing.two },
  dayBlock: { marginBottom: 4 },
  dayLabel: { fontSize: 13, fontWeight: '600', marginTop: 16, marginBottom: 6, paddingHorizontal: 2 },
  group: { borderWidth: 1, borderRadius: 16, paddingHorizontal: 14 },
  rowSep: { borderTopWidth: 1 },
  row: {
    flexDirection: 'row',
    gap: Spacing.two,
    paddingVertical: Spacing.two + 2,
    alignItems: 'flex-start',
  },
  dot: { width: 8, height: 8, borderRadius: 4, marginTop: 8, flexShrink: 0 },
  rowBody: { flex: 1, gap: 2 },
  message: { fontSize: 14, lineHeight: 20 },
  bold: { fontWeight: '700' },
  time: { fontSize: 12 },
  link: { fontSize: 13, fontWeight: '600', marginTop: 4 },
  more: { padding: Spacing.three, alignItems: 'center' },
});
