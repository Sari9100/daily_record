import type { Account } from '@/domain/ledger';
import type { FamilyMember } from '@/domain/schedule';

export type AccountLabel = { title: string; subtitle: string };

/** 소유자를 모를 때 쓰는 자리표시(거의 발생하지 않음 — 데이터 정합성 가드). */
const UNKNOWN_OWNER = '알 수 없음';

function findOwner(account: Account, members: FamilyMember[]): FamilyMember | undefined {
  if (account.ownerPersonId == null) return undefined;
  return members.find((m) => m.personId === account.ownerPersonId);
}

/**
 * 계좌 칩 표기(13번 §4.1, 18번 §3.4 표). relation→{title, subtitle}.
 * S1 구 거래입력폼 accountLabel의 "(배우자)/(자녀)" 접미사는 폐기 — 소유자 이름을 앞에 쓴다.
 */
export function accountLabel(account: Account, members: FamilyMember[]): AccountLabel {
  if (account.relation === 'OWNER') {
    return { title: account.name, subtitle: '내 계좌' };
  }
  if (account.relation === 'FAMILY') {
    return { title: account.name, subtitle: '가족 공용' };
  }
  if (account.relation === 'LEGACY_SHARED') {
    const owner = findOwner(account, members);
    const ownerName = owner?.name ?? UNKNOWN_OWNER;
    return { title: `${ownerName} · ${account.name}`, subtitle: '함께 쓰는 계좌' };
  }
  if (account.relation === 'CHILD_VIEW' || (account.relation === 'CREATOR' && account.ownerType === 'PERSON')) {
    const owner = findOwner(account, members);
    const ownerName = owner?.name ?? UNKNOWN_OWNER;
    const isChild = owner?.role === 'CHILD';
    return {
      title: `${ownerName} · ${account.name}`,
      subtitle: isChild ? '자녀 계좌' : `${ownerName} 계좌`,
    };
  }
  // 그 외(CREATOR && ownerType==='FAMILY' 등, 표에 없는 조합) — 안전한 기본값.
  return { title: account.name, subtitle: '' };
}
