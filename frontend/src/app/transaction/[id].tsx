import { useLocalSearchParams, useRouter } from 'expo-router';

import { EntryContainer } from '@/components/ledger/EntryContainer';
import { TransactionDetailBody } from '@/components/ledger/TransactionDetailBody';
import { useTransaction } from '@/api/ledger';

/**
 * 모바일·태블릿 라우트(UX-3 §2.6 — 데스크톱은 가계부 탭 2단에서 같은 본문을 바로 그린다).
 * [UX-7 U17] 제목 — `editRole`이 있으면(수정 가능) "거래 수정", 없으면(읽기 전용) "거래". 캐시를
 * 공유하는 같은 `useTransaction(id)`을 여기서도 불러 읽는다(`TransactionDetailBody`에 콜백을 두지 않는다).
 */
export default function TransactionDetailScreen() {
  const router = useRouter();
  const { id, tab } = useLocalSearchParams<{ id: string; tab?: string }>();
  const numId = Number(id);
  const txQ = useTransaction(numId);
  const title = txQ.data?.editRole != null ? '거래 수정' : '거래';

  return (
    <EntryContainer title={title} onClose={() => router.back()}>
      <TransactionDetailBody id={numId} onClose={() => router.back()} initialTab={tab === 'comments' ? 'comments' : undefined} />
    </EntryContainer>
  );
}
