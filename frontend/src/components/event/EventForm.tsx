import { createElement, useEffect, useRef, useState } from 'react';
import { Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { format, parseISO } from 'date-fns';

import { Button, Chip, MemberAvatar, TextField } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useCreateCollection, useLinkCollectionItems, useUpdateCollection } from '@/api/collection';
import { useFamilyMembers } from '@/api/schedule';
import { useCreateTag, useTags } from '@/api/tag';
import { useToastStore } from '@/store/toast';
import type { Collection, CollectionCreate } from '@/domain/collection';
import { CandidateImportCard, type CandidateSelection } from './CandidateImportCard';

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const EMPTY_SELECTION: CandidateSelection = { transactionIds: [], diaryIds: [], photoIds: [], count: 0 };

function startOfDayIso(date: string): string | null {
  if (!DATE_RE.test(date)) return null;
  const d = new Date(`${date}T00:00:00`);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

function endOfDayIso(date: string): string | null {
  if (!DATE_RE.test(date)) return null;
  const d = new Date(`${date}T23:59:59`);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

/** 날짜 입력(X15) — 기기 로컬 자정/23:59:59 를 ISO 로 보낸다. `ScheduleForm.toIso`와 같은 방식. */
function MiniDateField({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  const theme = useTheme();
  if (Platform.OS === 'web') {
    return (
      <View style={styles.dateField}>
        <Text style={[styles.dateLabel, { color: theme.textSecondary }]}>{label}</Text>
        {createElement('input', {
          type: 'date',
          value,
          onChange: (e: { target: { value: string } }) => onChange(e.target.value),
          style: {
            padding: 10,
            borderRadius: 8,
            border: `1px solid ${theme.ring}`,
            fontSize: 14,
            color: theme.text,
            backgroundColor: theme.surface,
            fontFamily: 'inherit',
          },
        })}
      </View>
    );
  }
  return <TextField label={label} value={value} onChangeText={onChange} placeholder="YYYY-MM-DD" autoCapitalize="none" />;
}

/**
 * 이벤트 만들기·수정 공용 폼(§2.4). 만들기 모드만 가져오기 카드(CandidateImportCard)를 보여준다.
 * 저장 흐름의 네비게이션(어디로 이동할지)은 호출부가 `onSaved`에서 결정한다(§2.7 — 진입점마다 다르다).
 */
export function EventForm({
  mode,
  initial,
  onSaved,
  onCancel,
}: {
  mode: 'create' | 'edit';
  /** edit 모드에서만 — 현재 값으로 폼을 채운다. */
  initial?: Collection;
  onSaved: (collection: Collection) => void;
  onCancel: () => void;
}) {
  const theme = useTheme();
  const membersQ = useFamilyMembers();
  const tagsQ = useTags();
  const createTagMut = useCreateTag();
  const createMut = useCreateCollection();
  const updateMut = useUpdateCollection();
  const linkMut = useLinkCollectionItems();
  const showToast = useToastStore((s) => s.showToast);

  const [name, setName] = useState(initial?.name ?? '');
  const [startDate, setStartDate] = useState(initial?.startedAt ? format(parseISO(initial.startedAt), 'yyyy-MM-dd') : '');
  const [endDate, setEndDate] = useState(initial?.endedAt ? format(parseISO(initial.endedAt), 'yyyy-MM-dd') : '');
  const [memberIds, setMemberIds] = useState<Set<number>>(() => new Set(initial?.memberIds ?? []));
  const [guestNames, setGuestNames] = useState<string[]>(initial?.guestNames ?? []);
  const [addingGuest, setAddingGuest] = useState(false);
  const [guestInput, setGuestInput] = useState('');
  const [moreOpen, setMoreOpen] = useState(mode === 'edit');
  const [description, setDescription] = useState(initial?.description ?? '');
  const [selectedTagIds, setSelectedTagIds] = useState<Set<number>>(new Set());
  const [newTagName, setNewTagName] = useState('');
  const [selection, setSelection] = useState<CandidateSelection>(EMPTY_SELECTION);
  const [error, setError] = useState<string | null>(null);

  // X10: 만들기는 가족 구성원 전부가 기본 선택 — membersQ 도착을 기다려 1회만 채운다.
  const memberSeededRef = useRef(false);
  useEffect(() => {
    if (mode === 'create' && !memberSeededRef.current && membersQ.data) {
      setMemberIds(new Set(membersQ.data.map((m) => m.personId)));
      memberSeededRef.current = true;
    }
  }, [mode, membersQ.data]);

  // 태그는 이름으로만 내려오므로, 태그 목록 도착 후 이름이 일치하는 id로 1회만 프리필.
  const tagSeededRef = useRef(false);
  useEffect(() => {
    if (initial && !tagSeededRef.current && tagsQ.data) {
      const ids = tagsQ.data.filter((t) => initial.tags.includes(t.name)).map((t) => t.id);
      setSelectedTagIds(new Set(ids));
      tagSeededRef.current = true;
    }
  }, [initial, tagsQ.data]);

  const toggleMember = (id: number) => {
    setMemberIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const toggleTag = (id: number) => {
    setSelectedTagIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const addNewTag = async () => {
    const trimmed = newTagName.trim();
    if (!trimmed) return;
    try {
      const tag = await createTagMut.mutateAsync(trimmed);
      setSelectedTagIds((prev) => new Set(prev).add(tag.id));
      setNewTagName('');
    } catch (e) {
      setError(e instanceof Error ? e.message : '태그 생성에 실패했습니다.');
    }
  };

  const addGuest = () => {
    const trimmed = guestInput.trim();
    if (!trimmed) {
      setAddingGuest(false);
      return;
    }
    if (trimmed.length > 30) {
      setError('게스트 이름은 30자 이하여야 합니다.');
      return;
    }
    setGuestNames((prev) => (prev.includes(trimmed) ? prev : [...prev, trimmed]));
    setGuestInput('');
    setAddingGuest(false);
  };

  const removeGuest = (target: string) => setGuestNames((prev) => prev.filter((n) => n !== target));

  const submitting = createMut.isPending || updateMut.isPending || linkMut.isPending;

  const submit = async () => {
    const trimmedName = name.trim();
    if (!trimmedName) {
      setError('이벤트 이름을 입력하세요.');
      return;
    }
    if (endDate && !startDate) {
      setError('시작일을 입력하세요.');
      return;
    }
    if (startDate && endDate && endDate < startDate) {
      setError('종료일이 시작일보다 빠를 수 없어요.');
      return;
    }
    setError(null);

    const body: CollectionCreate = {
      name: trimmedName,
      description: description.trim() || null,
      startedAt: startDate ? startOfDayIso(startDate) : null,
      endedAt: endDate ? endOfDayIso(endDate) : null,
      tagIds: [...selectedTagIds],
      memberIds: [...memberIds],
      guestNames: [...guestNames],
    };

    try {
      if (mode === 'create') {
        const created = await createMut.mutateAsync(body);
        if (selection.count > 0) {
          try {
            await linkMut.mutateAsync({
              id: created.id,
              body: { transactionIds: selection.transactionIds, diaryIds: selection.diaryIds, photoIds: selection.photoIds },
            });
          } catch {
            // X14: 이벤트는 이미 만들어졌으므로 그대로 진행하고 토스트로만 알린다(부분 연결은 없다 — V7 전체 롤백).
            showToast({ message: '이벤트는 만들었지만 가져오기에 실패했어요. ⋯ › 기록 가져오기로 다시 시도하세요' });
          }
        }
        onSaved(created);
      } else if (initial) {
        const updated = await updateMut.mutateAsync({ id: initial.id, body });
        onSaved(updated);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : '저장에 실패했습니다.');
    }
  };

  const buttonLabel = mode === 'edit' ? '저장' : selection.count > 0 ? `만들고 ${selection.count}개 가져오기` : '만들기';

  return (
    <View style={styles.form}>
      <TextField label="제목" value={name} onChangeText={setName} placeholder="예) 제주도 가족여행" />

      <Text style={[styles.label, { color: theme.textSecondary }]}>기간</Text>
      <View style={styles.dateRow}>
        <View style={styles.dateCol}>
          <MiniDateField label="시작일 (선택)" value={startDate} onChange={setStartDate} />
        </View>
        <View style={styles.dateCol}>
          <MiniDateField label="종료일 (선택)" value={endDate} onChange={setEndDate} />
        </View>
      </View>

      <Text style={[styles.label, { color: theme.textSecondary }]}>참여자</Text>
      <View style={styles.chips}>
        {(membersQ.data ?? []).map((m) => (
          <Chip
            key={m.personId}
            label={m.name}
            selected={memberIds.has(m.personId)}
            onPress={() => toggleMember(m.personId)}
            leading={<MemberAvatar personId={m.personId} size="sm" />}
          />
        ))}
        {guestNames.map((g) => (
          <Chip
            key={g}
            label={g}
            selected
            onPress={() => removeGuest(g)}
            leading={<Ionicons name="close" size={14} color={theme.textSecondary} />}
          />
        ))}
        {addingGuest ? (
          <View style={styles.guestInputRow}>
            <View style={styles.guestInput}>
              <TextField
                label=""
                value={guestInput}
                onChangeText={setGuestInput}
                placeholder="게스트 이름"
                onSubmitEditing={addGuest}
                autoFocus
              />
            </View>
            <Button label="추가" size="sm" variant="outline" onPress={addGuest} />
          </View>
        ) : (
          <Chip label="＋ 게스트" selected={false} onPress={() => setAddingGuest(true)} />
        )}
      </View>

      {mode === 'create' && <CandidateImportCard from={startDate || null} to={endDate || null} onSelectionChange={setSelection} />}

      <Pressable style={styles.moreRow} onPress={() => setMoreOpen((v) => !v)}>
        <Text style={[styles.moreLabel, { color: theme.textSecondary }]}>더 입력 (설명 · 태그)</Text>
        <Ionicons name={moreOpen ? 'chevron-down' : 'chevron-forward'} size={16} color={theme.textSecondary} />
      </Pressable>

      {moreOpen && (
        <View style={styles.moreBody}>
          <TextField label="설명 (선택)" value={description} onChangeText={setDescription} placeholder="설명" />
          <Text style={[styles.label, { color: theme.textSecondary }]}>태그 (선택, 검색 목적)</Text>
          <View style={styles.chips}>
            {(tagsQ.data ?? []).map((t) => (
              <Chip key={t.id} label={t.name} selected={selectedTagIds.has(t.id)} onPress={() => toggleTag(t.id)} />
            ))}
          </View>
          <View style={styles.newTagRow}>
            <View style={styles.newTagInput}>
              <TextField label="새 태그" value={newTagName} onChangeText={setNewTagName} placeholder="예) 여행" onSubmitEditing={addNewTag} />
            </View>
            <Button label="추가" variant="outline" onPress={addNewTag} loading={createTagMut.isPending} disabled={createTagMut.isPending} style={styles.addTagBtn} />
          </View>
        </View>
      )}

      {error && <Text style={{ color: theme.danger, fontSize: 14 }}>{error}</Text>}

      <View style={styles.actions}>
        <Button label="취소" variant="outline" onPress={onCancel} style={styles.flexBtn} />
        <Button label={buttonLabel} onPress={submit} loading={submitting} disabled={submitting} style={styles.flexBtn} />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  form: { gap: Spacing.two },
  label: { fontSize: 13, fontWeight: '600', marginTop: 4 },
  dateRow: { flexDirection: 'row', gap: Spacing.two },
  dateCol: { flex: 1 },
  dateField: { gap: 4 },
  dateLabel: { fontSize: 13, fontWeight: '600' },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.two, alignItems: 'center' },
  guestInputRow: { flexDirection: 'row', gap: Spacing.two, alignItems: 'center' },
  guestInput: { width: 140 },
  moreRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingVertical: Spacing.two },
  moreLabel: { fontSize: 14, fontWeight: '600' },
  moreBody: { gap: Spacing.two },
  newTagRow: { flexDirection: 'row', gap: Spacing.two, alignItems: 'flex-end' },
  newTagInput: { flex: 1 },
  addTagBtn: { paddingHorizontal: Spacing.three },
  actions: { flexDirection: 'row', gap: 12, marginTop: 14 },
  flexBtn: { flex: 1 },
});
