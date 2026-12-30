import { useState } from 'react';
import { StyleSheet } from 'react-native';

import { BottomSheetModal, Button } from '@/components/ui';
import { CollectionPicker } from '@/components/CollectionPicker';
import { Spacing } from '@/constants/theme';

/**
 * [architecture/64] "미정리 사진" 화면에서 선택한 사진들을 붙일 이벤트 하나를 고른다.
 * 새 이벤트 생성은 일정 작성 화면의 몫이라 여기서는 `allowCreate=false`(기존 이벤트만).
 */
export function CollectionAttachSheet({
  visible,
  onClose,
  onConfirm,
}: {
  visible: boolean;
  onClose: () => void;
  onConfirm: (collectionId: number) => void;
}) {
  const [collectionId, setCollectionId] = useState<number | null>(null);

  return (
    <BottomSheetModal
      visible={visible}
      onClose={() => {
        setCollectionId(null);
        onClose();
      }}
      title="이벤트에 첨부">
      <CollectionPicker value={collectionId} onChange={setCollectionId} allowCreate={false} />
      <Button
        label="첨부"
        onPress={() => {
          if (collectionId == null) return;
          onConfirm(collectionId);
          setCollectionId(null);
        }}
        disabled={collectionId == null}
        style={styles.confirm}
      />
    </BottomSheetModal>
  );
}

const styles = StyleSheet.create({
  confirm: { marginTop: Spacing.three },
});
