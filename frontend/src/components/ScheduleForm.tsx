import { useMemo, useState } from 'react';
import { KeyboardAvoidingView, Platform, ScrollView, StyleSheet, Text, View } from 'react-native';
import { format, parseISO } from 'date-fns';

import { CollectionPicker } from '@/components/CollectionPicker';
import { SegmentedControl, TextField, Toggle } from '@/components/ui';
import { DateInput } from '@/components/form/DateInput';
import { FieldLabel } from '@/components/form/FieldLabel';
import { FormCard, FormCardRow, FormCardSep } from '@/components/form/FormCard';
import { FormFooter } from '@/components/form/FormFooter';
import { MemberChips } from '@/components/form/MemberChips';
import { MoreRow } from '@/components/form/MoreRow';
import { TimeInput } from '@/components/form/TimeInput';
import { VisibilityChips } from '@/components/form/VisibilityChips';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useCollections } from '@/api/collection';
import { useFamilyMembers } from '@/api/schedule';
import type { Schedule, ScheduleCreate, ScheduleType } from '@/domain/schedule';
import type { Visibility } from '@/domain/types';

const TYPE_OPTIONS: { value: ScheduleType; label: string }[] = [
  { value: 'EVENT', label: '일정' },
  { value: 'TODO', label: '할일' },
  { value: 'REMINDER', label: '리마인더' },
];

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const TIME_RE = /^\d{2}:\d{2}$/;

function toIso(date: string, time: string): string | null {
  const d = new Date(`${date}T${time}:00`);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

/** [P11] "볼 수 있는 사람" 줄 — 나만=나, 지정한 사람=나+참여자, 부모님=부모 이름, 가족 모두=가족 모두. */
function visibleToLabel(visibility: Visibility, participantNames: string[], parentNames: string[]): string {
  if (visibility === 'SHARED_PERSONAL') return participantNames.length > 0 ? `나, ${participantNames.join(', ')}` : '나';
  if (visibility === 'PARENTS') return parentNames.length > 0 ? parentNames.join(', ') : '부모님';
  if (visibility === 'FAMILY') return '가족 모두';
  return '나';
}

/**
 * 일정 작성/편집(H6, 스펙 34). 목업 순서: 제목 → 유형(P4) → 시간 카드 → 참여자(P6) →
 * (반복, 있으면 읽기 전용 P8) → 이벤트 → 공개 범위(P11) → 더 입력(장소·메모, P10) → 고정 저장(P3).
 */
export function ScheduleForm({
  initial,
  submitting,
  submitLabel,
  onSubmit,
  onDelete,
  deleting,
}: {
  /** 편집 시 전체 Schedule, 신규 작성 시 collectionId 등 일부 필드만 prefill 가능. */
  initial?: Partial<Schedule>;
  submitting: boolean;
  submitLabel: string;
  onSubmit: (body: ScheduleCreate) => Promise<void>;
  onDelete?: () => void;
  deleting?: boolean;
}) {
  const theme = useTheme();
  const membersQ = useFamilyMembers();
  const collectionsQ = useCollections();
  const today = format(new Date(), 'yyyy-MM-dd');
  const timed = initial && !initial.allDay && initial.startedAt ? parseISO(initial.startedAt) : null;

  const [title, setTitle] = useState(initial?.title ?? '');
  const [type, setType] = useState<ScheduleType>(initial?.scheduleType ?? 'EVENT');
  const [allDay, setAllDay] = useState(initial?.allDay ?? false);
  const [date, setDate] = useState(timed ? format(timed, 'yyyy-MM-dd') : today);
  const [startTime, setStartTime] = useState(timed ? format(timed, 'HH:mm') : '09:00');
  const [endTime, setEndTime] = useState(initial?.endedAt ? format(parseISO(initial.endedAt), 'HH:mm') : '10:00');
  const [startDate, setStartDate] = useState(initial?.allDay && initial.startDate ? initial.startDate : today);
  const [endDate, setEndDate] = useState(initial?.allDay && initial.endDate ? initial.endDate : '');
  const [visibility, setVisibility] = useState<Visibility>(initial?.visibility ?? 'PRIVATE');
  // [P6] 참여자 칩 하나로 합침 — 초기값은 subjects ∪ participants.
  const [members, setMembers] = useState<Set<number>>(new Set([...(initial?.subjects ?? []), ...(initial?.participants ?? [])]));
  const [location, setLocation] = useState(initial?.location ?? '');
  const [description, setDescription] = useState(initial?.description ?? '');
  const [collectionId, setCollectionId] = useState<number | null>(initial?.collectionId ?? null);
  const [moreOpen, setMoreOpen] = useState(!!(initial?.location || initial?.description));
  const [eventOpen, setEventOpen] = useState(!!initial?.collectionId);
  const [error, setError] = useState<string | null>(null);

  const toggleMember = (id: number) =>
    setMembers((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  // 새 묶음 생성 시 이 일정의 날짜를 그대로 넘겨준다(묶음은 날짜 기준).
  const suggestedDates = useMemo(() => {
    if (allDay) {
      const start = DATE_RE.test(startDate) ? toIso(startDate, '00:00') : null;
      const endBase = endDate && DATE_RE.test(endDate) ? endDate : startDate;
      const end = DATE_RE.test(endBase) ? toIso(endBase, '23:59') : null;
      return { startedAt: start, endedAt: end };
    }
    const start = DATE_RE.test(date) && TIME_RE.test(startTime) ? toIso(date, startTime) : null;
    const end = DATE_RE.test(date) && TIME_RE.test(endTime) ? toIso(date, endTime) : null;
    return { startedAt: start, endedAt: end };
  }, [allDay, startDate, endDate, date, startTime, endTime]);

  const build = (): ScheduleCreate | string => {
    if (!title.trim()) return '제목을 입력하세요.';
    const memberIds = [...members];
    const base: ScheduleCreate = {
      title: title.trim(),
      description: description.trim() || null,
      location: location.trim() || null,
      allDay,
      visibility,
      scheduleType: type,
      collectionId,
      // [P6] subjectPersonIds = participantPersonIds = 선택한 참여자(공개 범위와 무관하게 같은 집합).
      subjectPersonIds: memberIds,
      participantPersonIds: memberIds,
      // [P7] 데이터 손실 수정 — 지금 값을 그대로 유지해 항상 보낸다(앱은 반복을 만들지 않는다, P8).
      recurrenceRule: initial?.recurrenceRule ?? null,
    };
    if (allDay) {
      if (!DATE_RE.test(startDate)) return '시작 날짜를 입력하세요.';
      if (endDate && !DATE_RE.test(endDate)) return '종료 날짜 형식이 올바르지 않습니다.';
      if (endDate && endDate < startDate) return '종료 날짜는 시작보다 빠를 수 없습니다.';
      return { ...base, startDate, endDate: endDate || null, startedAt: null, endedAt: null };
    }
    if (!DATE_RE.test(date)) return '날짜를 입력하세요.';
    if (!TIME_RE.test(startTime)) return '시작 시각을 입력하세요.';
    if (endTime && !TIME_RE.test(endTime)) return '종료 시각 형식이 올바르지 않습니다.';
    const startedAt = toIso(date, startTime);
    if (!startedAt) return '시작 일시가 올바르지 않습니다.';
    const endedAt = endTime ? toIso(date, endTime) : null;
    if (endTime && endedAt && endedAt < startedAt) return '종료 시각은 시작보다 빠를 수 없습니다.';
    return { ...base, startedAt, endedAt, startDate: null, endDate: null };
  };

  const submit = async () => {
    const result = build();
    if (typeof result === 'string') {
      setError(result);
      return;
    }
    setError(null);
    try {
      await onSubmit(result);
    } catch (e) {
      setError(e instanceof Error ? e.message : '저장에 실패했습니다.');
    }
  };

  const participantNames = (membersQ.data ?? []).filter((m) => members.has(m.personId)).map((m) => m.name);
  const parentNames = (membersQ.data ?? []).filter((m) => m.role === 'PARENT').map((m) => m.name);
  const eventName = collectionId != null ? (collectionsQ.data ?? []).find((c) => c.id === collectionId)?.name : undefined;

  return (
    <KeyboardAvoidingView style={[styles.flex, { backgroundColor: theme.surface }]} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        <TextField label="제목" value={title} onChangeText={setTitle} placeholder="제목" />

        <SegmentedControl options={TYPE_OPTIONS} value={type} onChange={setType} />

        <FormCard>
          <FormCardRow>
            <Text style={[styles.cardLabel, { color: theme.text }]}>종일</Text>
            <Toggle value={allDay} onValueChange={setAllDay} />
          </FormCardRow>
          <FormCardSep />
          {allDay ? (
            <>
              <DateInput label="시작 날짜" value={startDate} onChange={setStartDate} />
              <View style={styles.gapRow}>
                <DateInput label="끝 날짜 (선택)" value={endDate} onChange={setEndDate} />
              </View>
            </>
          ) : (
            <>
              <DateInput label="날짜" value={date} onChange={setDate} />
              <View style={[styles.timeRow, styles.gapRow]}>
                <View style={styles.flex}>
                  <TimeInput label="시작" value={startTime} onChange={setStartTime} />
                </View>
                <View style={styles.flex}>
                  <TimeInput label="끝 (선택)" value={endTime} onChange={setEndTime} />
                </View>
              </View>
            </>
          )}
        </FormCard>

        <FieldLabel>참여자</FieldLabel>
        <MemberChips members={membersQ.data ?? []} selected={members} onToggle={toggleMember} />

        {initial?.recurrenceRule && (
          <Text style={[styles.recurrenceLine, { color: theme.textSecondary }]}>반복 · Google 캘린더에서 설정됨</Text>
        )}

        <MoreRow label="이벤트" valueLabel={eventName ?? '선택 안 함'} open={eventOpen} onPress={() => setEventOpen((v) => !v)} />
        {eventOpen && <CollectionPicker value={collectionId} onChange={setCollectionId} suggestedDates={suggestedDates} />}

        <FieldLabel>공개 범위</FieldLabel>
        <VisibilityChips value={visibility} onChange={setVisibility} visibleToLabel={visibleToLabel(visibility, participantNames, parentNames)} />

        <MoreRow label="더 입력" open={moreOpen} onPress={() => setMoreOpen((v) => !v)} />
        {moreOpen && (
          <>
            <TextField label="장소 (선택)" value={location} onChangeText={setLocation} placeholder="장소" />
            <TextField label="메모 (선택)" value={description} onChangeText={setDescription} placeholder="메모" />
          </>
        )}

        {error && <Text style={{ color: theme.danger, fontSize: 14 }}>{error}</Text>}
      </ScrollView>

      <FormFooter submitLabel={submitLabel} onSubmit={submit} submitting={submitting} onDelete={onDelete} deleting={deleting} />
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  container: { padding: Spacing.three, gap: Spacing.three },
  cardLabel: { fontSize: 15 },
  gapRow: { marginTop: Spacing.two },
  timeRow: { flexDirection: 'row', gap: Spacing.two },
  recurrenceLine: { fontSize: 13 },
});
