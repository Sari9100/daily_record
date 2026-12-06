import type { Account } from '@/domain/ledger';
import type { FamilyRole, Visibility } from '@/domain/types';

/** 이 파일이 필요한 최소 구성원 모양. `GET /family`(FamilyMember)·`domain/schedule.ts`의 상위집합. */
export type VisibleToMember = { personId: number; name: string; role: FamilyRole };

/** 이 파일이 필요한 최소 계좌 모양. `domain/ledger.ts`의 `Account`로 바로 넘겨도 된다. */
export type VisibleToAccount = Pick<Account, 'ownerPersonId' | 'relation'>;

/**
 * 저장되면 이 거래를 누가 보게 되는지(화면 표시용 근사, UX-2 §3.7). 서버 판정(S2 R1~R5)을 대체하지 않는다.
 * "나"는 항상 포함하고 먼저 온다. 같은 사람이 여러 이유로 걸리면 먼저 붙은 이유(계좌 사유)를 유지한다.
 */
export function visibleTo(input: {
  me: VisibleToMember;
  members: VisibleToMember[];
  visibility: Visibility;
  accounts: VisibleToAccount[];
  myShareLedgerWithParents: boolean;
}): { label: string; reasons: string[] } {
  const { me, members, visibility, accounts, myShareLedgerWithParents } = input;

  const seen = new Set<number>();
  const display: string[] = [];

  const addPerson = (personId: number, text: string) => {
    if (personId === me.personId) return;
    if (seen.has(personId)) return;
    seen.add(personId);
    display.push(text);
  };

  const addFree = (text: string) => {
    if (!display.includes(text)) display.push(text);
  };

  // R2: 계좌 소유자가 나 아님 → "소유자이름(계좌 주인)". 가족 공용 계좌 → 다른 부모 전원 "(공용 계좌)".
  for (const account of accounts) {
    if (account.relation === 'FAMILY') {
      for (const m of members) {
        if (m.role === 'PARENT') addPerson(m.personId, `${m.name}(공용 계좌)`);
      }
    } else if (account.ownerPersonId != null) {
      const owner = members.find((m) => m.personId === account.ownerPersonId);
      if (owner) addPerson(owner.personId, `${owner.name}(계좌 주인)`);
    }
  }

  // R3: 내가 자녀이고 부모님께 가계부 공개 중이면, 공개 범위와 무관하게(PRIVATE 포함) 부모님이 자동 열람한다
  // (backend LedgerAccessFragments.xml — created_by in openChildIds 조건에 visibility 조건 없음, A8도 동일).
  if (me.role === 'CHILD' && myShareLedgerWithParents) {
    addFree('부모님(자동 열람)');
  }

  // R5: PARENTS → 부모 전원, FAMILY → 가족 모두.
  if (visibility === 'PARENTS') {
    for (const m of members) if (m.role === 'PARENT') addPerson(m.personId, m.name);
  } else if (visibility === 'FAMILY') {
    for (const m of members) addPerson(m.personId, m.name);
  }

  const label = ['나', ...display].join(' · ');
  return { label, reasons: display };
}
