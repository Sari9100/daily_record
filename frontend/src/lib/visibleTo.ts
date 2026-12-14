import type { Account } from '@/domain/ledger';
import type { FamilyRole, Visibility } from '@/domain/types';

/** 이 파일이 필요한 최소 구성원 모양. `GET /family`(FamilyMember)·`domain/schedule.ts`의 상위집합. */
export type VisibleToMember = { personId: number; name: string; role: FamilyRole };

/** 이 파일이 필요한 최소 계좌 모양. `domain/ledger.ts`의 `Account`로 바로 넘겨도 된다. */
export type VisibleToAccount = Pick<Account, 'ownerPersonId' | 'relation'>;

/** [UX-7 U9] 카드에서 아바타를 그리는 데 쓴다 — `personId`가 없으면(자동 열람 등) 아바타를 생략한다. */
export type VisibleToPerson = { personId: number | null; text: string };

/**
 * 저장되면 이 거래를 누가 보게 되는지(화면 표시용 근사, UX-2 §3.7). 서버 판정(S2 R1~R5)을 대체하지 않는다.
 * 기준 인물(기본 `me`, 소유자 수정·읽기전용에서는 `author`로 넘겨 "쓴 사람" 기준으로 계산한다, U9)은
 * 항상 포함하고 먼저 온다 — 기준 인물이 나 자신이면 "나", 아니면 그 사람 이름. 같은 사람이 여러 이유로
 * 걸리면 먼저 붙은 이유(계좌 사유)를 유지한다. `author`를 넘기지 않는 기존 호출(입력 화면·설정 미리보기)은
 * 전과 똑같이 "나" 기준으로 계산된다.
 */
export function visibleTo(input: {
  me: VisibleToMember;
  members: VisibleToMember[];
  visibility: Visibility;
  accounts: VisibleToAccount[];
  myShareLedgerWithParents: boolean;
  /** [U9] 넘기면 이 사람 기준으로 계산한다(안 넘기면 `me` 기준 — 기존 동작 그대로). */
  author?: VisibleToMember;
}): { label: string; reasons: string[]; people: VisibleToPerson[] } {
  const { me, members, visibility, accounts, myShareLedgerWithParents, author } = input;
  const base = author ?? me;

  const seen = new Set<number>();
  const display: string[] = [];
  const people: VisibleToPerson[] = [];

  const addPerson = (personId: number, text: string) => {
    if (personId === base.personId) return;
    if (seen.has(personId)) return;
    seen.add(personId);
    display.push(text);
    people.push({ personId, text });
  };

  const addFree = (text: string) => {
    if (display.includes(text)) return;
    display.push(text);
    people.push({ personId: null, text });
  };

  // R2: 계좌 소유자가 기준 인물 아님 → "소유자이름(계좌 주인)". 가족 공용 계좌 → 다른 부모 전원 "(공용 계좌)".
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

  // R3: 기준 인물이 자녀이고 부모님께 가계부 공개 중이면, 공개 범위와 무관하게(PRIVATE 포함) 부모님이
  // 자동 열람한다(backend LedgerAccessFragments.xml — created_by in openChildIds 조건에 visibility
  // 조건 없음, A8도 동일). 기준이 `author`일 때는 호출부가 그 사람의 공개 설정값을 넘겨야 한다(U9).
  if (base.role === 'CHILD' && myShareLedgerWithParents) {
    addFree('부모님(자동 열람)');
  }

  // R5: PARENTS → 부모 전원, FAMILY → 가족 모두.
  if (visibility === 'PARENTS') {
    for (const m of members) if (m.role === 'PARENT') addPerson(m.personId, m.name);
  } else if (visibility === 'FAMILY') {
    for (const m of members) addPerson(m.personId, m.name);
  }

  const baseLabel = base.personId === me.personId ? '나' : base.name;
  const label = [baseLabel, ...display].join(' · ');
  return { label, reasons: display, people: [{ personId: base.personId, text: baseLabel }, ...people] };
}
