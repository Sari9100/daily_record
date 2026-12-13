import { type ReactNode, useEffect, useMemo, useState } from 'react';
import { KeyboardAvoidingView, Platform, ScrollView, StyleSheet, Text, View } from 'react-native';
import { format } from 'date-fns';

import { CollectionPicker } from '@/components/CollectionPicker';
import { TagPicker } from '@/components/TagPicker';
import { Chip, TextField } from '@/components/ui';
import { DateInput } from '@/components/form/DateInput';
import { FieldLabel } from '@/components/form/FieldLabel';
import { FormFooter } from '@/components/form/FormFooter';
import { MoreRow } from '@/components/form/MoreRow';
import { VisibilityChips } from '@/components/form/VisibilityChips';
import { Spacing } from '@/constants/theme';
import { useTheme } from '@/hooks/use-theme';
import { useFamilyMembers } from '@/api/schedule';
import { useTags } from '@/api/tag';
import type { Diary, DiaryCreate } from '@/domain/diary';
import type { Visibility } from '@/domain/types';

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

/** [P11] 나만=나, 지정한 사람=나+지정 대상, 부모님=부모 이름, 가족 모두=가족 모두. */
function visibleToLabel(visibility: Visibility, subjectNames: string[], parentNames: string[]): string {
  if (visibility === 'SHARED_PERSONAL') return subjectNames.length > 0 ? `나, ${subjectNames.join(', ')}` : '나';
  if (visibility === 'PARENTS') return parentNames.length > 0 ? parentNames.join(', ') : '부모님';
  if (visibility === 'FAMILY') return '가족 모두';
  return '나';
}

/**
 * 기록 작성/편집(H7 모양, 스펙 34). 목업 순서: (새 기록만 `header` — 사진 먼저) → 제목(선택) →
 * 내용 → 공개 범위(P11) → 더 입력(날짜·이벤트·태그, P10) → 고정 저장(P3).
 *
 * `controlledRecordedOn`·`controlledCollectionId`는 새 기록(H7)의 촬영일/이벤트 제안(P14)이
 * 이 폼 밖(사진 격자를 쥔 `app/diary/new.tsx`)에서 결정되므로 선택적으로 바깥에서 값을 밀어
 * 넣을 수 있게 한다 — 안 주면(편집 화면 그대로) 지금처럼 내부 상태로만 동작한다.
 */
export function DiaryForm({
  initial,
  submitting,
  submitLabel,
  onSubmit,
  onDelete,
  deleting,
  children,
  header,
  controlledRecordedOn,
  controlledCollectionId,
  recordedOnHint,
}: {
  /** 편집 시 전체 Diary, 신규 작성 시 collectionId 등 일부 필드만 prefill 가능. */
  initial?: Partial<Diary>;
  submitting: boolean;
  submitLabel: string;
  onSubmit: (body: DiaryCreate) => Promise<void>;
  onDelete?: () => void;
  deleting?: boolean;
  children?: ReactNode;
  /** 새 기록(H7)의 사진 격자·배너 자리(§2.1). */
  header?: ReactNode;
  controlledRecordedOn?: { value: string; onChange: (v: string) => void };
  controlledCollectionId?: { value: number | null; onChange: (v: number | null) => void };
  /** [problems/30 B1] 날짜 필드 바로 아래에 보일 안내("촬영일로 채웠어요") — 편집 화면은 안 준다. */
  recordedOnHint?: string;
}) {
  const theme = useTheme();
  const membersQ = useFamilyMembers();
  const tagsQ = useTags();

  const [title, setTitle] = useState(initial?.title ?? '');
  const [content, setContent] = useState(initial?.content ?? '');
  const [recordedOnState, setRecordedOnState] = useState(initial?.recordedOn ?? format(new Date(), 'yyyy-MM-dd'));
  const [visibility, setVisibility] = useState<Visibility>(initial?.visibility ?? 'PRIVATE');
  const [subjects, setSubjects] = useState<Set<number>>(new Set(initial?.subjects ?? []));
  const [collectionIdState, setCollectionIdState] = useState<number | null>(initial?.collectionId ?? null);
  const [selectedTagIds, setSelectedTagIds] = useState<number[]>([]);
  const [tagsInitialized, setTagsInitialized] = useState(false);
  const [moreOpen, setMoreOpen] = useState(!!(initial?.collectionId || (initial?.tags && initial.tags.length > 0)));
  const [error, setError] = useState<string | null>(null);

  const recordedOn = controlledRecordedOn?.value ?? recordedOnState;
  const setRecordedOn = controlledRecordedOn?.onChange ?? setRecordedOnState;
  const collectionId = controlledCollectionId?.value ?? collectionIdState;
  const setCollectionId = controlledCollectionId?.onChange ?? setCollectionIdState;

  // 편집 시 initial.tags(이름 배열)를 태그 목록 로드 후 id 로 매칭해 한 번만 초기 선택한다.
  const initialTagIds = useMemo(() => {
    if (!initial?.tags || !tagsQ.data) return [];
    const byName = new Map(tagsQ.data.map((t) => [t.name, t.id]));
    return initial.tags.map((name) => byName.get(name)).filter((id): id is number => id != null);
  }, [initial?.tags, tagsQ.data]);

  useEffect(() => {
    if (!tagsInitialized && tagsQ.data) {
      setSelectedTagIds(initialTagIds);
      setTagsInitialized(true);
    }
  }, [tagsInitialized, tagsQ.data, initialTagIds]);

  const toggleSubject = (id: number) =>
    setSubjects((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  const submit = async () => {
    if (!content.trim()) {
      setError('내용을 입력하세요.'); // [P17]
      return;
    }
    if (!DATE_RE.test(recordedOn)) {
      setError('날짜를 YYYY-MM-DD 형식으로 입력하세요.');
      return;
    }
    setError(null);
    try {
      await onSubmit({
        title: title.trim() || null,
        content: content.trim(),
        visibility,
        recordedOn,
        collectionId,
        subjectPersonIds: visibility === 'SHARED_PERSONAL' ? Array.from(subjects) : [],
        tagIds: selectedTagIds,
      });
    } catch (e) {
      setError(e instanceof Error ? e.message : '저장에 실패했습니다.');
    }
  };

  const subjectNames = (membersQ.data ?? []).filter((m) => subjects.has(m.personId)).map((m) => m.name);
  const parentNames = (membersQ.data ?? []).filter((m) => m.role === 'PARENT').map((m) => m.name);

  return (
    <KeyboardAvoidingView style={[styles.flex, { backgroundColor: theme.background }]} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        {header}

        <TextField label="제목 (선택)" value={title} onChangeText={setTitle} placeholder="제목" />

        <TextField label="내용" value={content} onChangeText={setContent} placeholder="오늘의 기록" multiline style={styles.multiline} />

        {/* [problems/30 B1] 새 기록(H7)도 날짜를 보인다 — 사용자가 직접 바꿀 수 있어야 자동 채움을
            끌 수 있다(부모가 onChange를 감싸 "직접 바꿈"을 안다). 편집은 지금처럼 내부 상태로만. */}
        <DateInput label="날짜" value={recordedOn} onChange={setRecordedOn} />
        {recordedOnHint && <Text style={[styles.hint, { color: theme.textSecondary }]}>{recordedOnHint}</Text>}

        <FieldLabel>공개 범위</FieldLabel>
        <VisibilityChips value={visibility} onChange={setVisibility} visibleToLabel={visibleToLabel(visibility, subjectNames, parentNames)} />

        {visibility === 'SHARED_PERSONAL' && (
          <View style={styles.subjectChips}>
            {(membersQ.data ?? []).map((m) => (
              <Chip key={m.personId} label={m.name} selected={subjects.has(m.personId)} onPress={() => toggleSubject(m.personId)} />
            ))}
          </View>
        )}

        <MoreRow label="더 입력" open={moreOpen} onPress={() => setMoreOpen((v) => !v)} />
        {moreOpen && (
          <>
            <FieldLabel>이벤트 (선택)</FieldLabel>
            <CollectionPicker value={collectionId} onChange={setCollectionId} allowCreate={false} />
            <FieldLabel>태그 (선택)</FieldLabel>
            <TagPicker value={selectedTagIds} onChange={setSelectedTagIds} />
          </>
        )}

        {error && <Text style={{ color: theme.danger, fontSize: 14 }}>{error}</Text>}

        {/* 사진 섹션 등 추가 영역(편집 화면에서 주입) */}
        {children}
      </ScrollView>

      <FormFooter submitLabel={submitLabel} onSubmit={submit} submitting={submitting} onDelete={onDelete} deleting={deleting} />
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1 },
  container: { padding: Spacing.three, gap: Spacing.three },
  multiline: { minHeight: 120, textAlignVertical: 'top' },
  subjectChips: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.two },
  hint: { fontSize: 12, marginTop: -Spacing.two },
});
