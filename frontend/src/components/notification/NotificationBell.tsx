import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useRouter } from 'expo-router';

import { useBreakpoint } from '@/hooks/use-breakpoint';
import { useTheme } from '@/hooks/use-theme';
import { useUnreadCount } from '@/api/notification';
import { NotificationPopover } from './NotificationPopover';

/**
 * [N17, UX-7 U1] 벨 + 읽지 않은 수 배지(99+, 0이면 배지 없음). 모바일은 눌렀을 때 /notifications 로
 * 이동, 태블릿·데스크톱은 팝오버를 연다. 머리 줄(`AppHeader`)·가계부·캘린더 데스크톱 머리 줄이 그린다
 * (더 이상 사이드바·레일에는 없다).
 */
export function NotificationBell() {
  const theme = useTheme();
  const router = useRouter();
  const breakpoint = useBreakpoint();
  const isMobile = breakpoint === 'mobile';
  const countQ = useUnreadCount();
  const [open, setOpen] = useState(false);
  const count = countQ.data ?? 0;

  const onPress = () => {
    if (isMobile) {
      router.push('/notifications');
    } else {
      setOpen((v) => !v);
    }
  };

  return (
    <View>
      <Pressable onPress={onPress} hitSlop={8} accessibilityLabel="알림" style={styles.btn}>
        <Ionicons name="notifications-outline" size={20} color={theme.text} />
        {count > 0 && (
          // 목업 `.iconbtn .n`(top:2·right:0·18×18). 배경은 라이트·다크에서 같은 값인 theme.danger를
          // 써서(dangerInk는 다크에서 밝은 분홍이라 흰 글자 대비가 깨진다) 글자색을 조건 분기 없이 고정한다.
          <View style={[styles.badge, { backgroundColor: theme.danger }]}>
            <Text style={styles.badgeText}>{count > 99 ? '99+' : count}</Text>
          </View>
        )}
      </Pressable>
      {!isMobile && <NotificationPopover visible={open} onClose={() => setOpen(false)} />}
    </View>
  );
}

const styles = StyleSheet.create({
  btn: { width: 44, height: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center' },
  badge: {
    position: 'absolute',
    top: 2,
    right: 0,
    minWidth: 18,
    height: 18,
    borderRadius: 9,
    paddingHorizontal: 4,
    alignItems: 'center',
    justifyContent: 'center',
  },
  badgeText: { color: '#fff', fontSize: 11, fontWeight: '700' },
});
