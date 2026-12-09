import { SafeAreaView } from 'react-native-safe-area-context';

import { AccountsView } from '@/components/ledger/AccountsView';
import { useTheme } from '@/hooks/use-theme';

/** `/accounts` 라우트(UX-3 §2.5) — 본문은 가계부 탭의 계좌 세그먼트와 같은 `AccountsView`를 그대로 쓴다. */
export default function AccountsScreen() {
  const theme = useTheme();
  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: theme.background }} edges={['bottom']}>
      <AccountsView />
    </SafeAreaView>
  );
}
