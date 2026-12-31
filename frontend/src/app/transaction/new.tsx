import { useLocalSearchParams, useRouter } from 'expo-router';

import { EntryContainer } from '@/components/ledger/EntryContainer';
import { TransactionEntry, type TransactionInitial } from '@/components/ledger/TransactionEntry';
import { today, withDate } from '@/lib/occurredAt';
import type { TransactionType } from '@/domain/ledger';

function isTransactionType(v: string | undefined): v is TransactionType {
  return v === 'EXPENSE' || v === 'INCOME' || v === 'TRANSFER';
}

export default function NewTransactionScreen() {
  const router = useRouter();
  const { collectionId, date, type } = useLocalSearchParams<{ collectionId?: string; date?: string; type?: string }>();

  // ?collectionId·?date·?type 쿼리를 초기값으로 반영(18번 §3.9). 날짜는 선택한 날짜 + 현재 시:분(§3.3).
  const initial: TransactionInitial = {};
  if (collectionId) initial.collectionId = Number(collectionId);
  if (date) {
    const occurredAt = withDate(today(), date);
    if (occurredAt) initial.occurredAt = occurredAt;
  }
  if (isTransactionType(type)) initial.type = type;

  return (
    <EntryContainer title="거래 입력" onClose={() => router.back()} hideHeader>
      <TransactionEntry
        mode="create"
        initial={Object.keys(initial).length > 0 ? initial : undefined}
        onSaved={() => router.back()}
        onClose={() => router.back()}
      />
    </EntryContainer>
  );
}
