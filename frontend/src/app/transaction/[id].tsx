import { useLocalSearchParams, useRouter } from 'expo-router';

import { EntryContainer } from '@/components/ledger/EntryContainer';
import { TransactionDetailBody } from '@/components/ledger/TransactionDetailBody';

/** 모바일·태블릿 라우트(UX-3 §2.6 — 데스크톱은 가계부 탭 2단에서 같은 본문을 바로 그린다). */
export default function TransactionDetailScreen() {
  const router = useRouter();
  const { id } = useLocalSearchParams<{ id: string }>();
  const numId = Number(id);

  return (
    <EntryContainer title="거래" onClose={() => router.back()}>
      <TransactionDetailBody id={numId} onClose={() => router.back()} />
    </EntryContainer>
  );
}
