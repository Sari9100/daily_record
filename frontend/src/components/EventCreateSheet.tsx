import { ScrollView, useWindowDimensions } from 'react-native';
import { useRouter } from 'expo-router';

import { BottomSheetModal } from '@/components/ui';
import { EventForm } from '@/components/event/EventForm';
import { useEventCreateStore } from '@/store/eventCreate';

/**
 * 이벤트 만들기 시트(E3, §2.4·§2.7). ＋ 시트의 "이벤트" 타일과 이벤트 탭의 "이벤트 만들기" 링크가
 * 같은 전역 스토어(`store/eventCreate.ts`)로 이 시트를 연다. 내용은 공용 폼 `EventForm`(만들기 모드).
 */
export function EventCreateSheet() {
  const router = useRouter();
  const { height } = useWindowDimensions();
  const visible = useEventCreateStore((s) => s.visible);
  const close = useEventCreateStore((s) => s.close);

  return (
    <BottomSheetModal visible={visible} onClose={close} title="새 이벤트">
      <ScrollView style={{ maxHeight: height * 0.7 }} keyboardShouldPersistTaps="handled">
        {/* BottomSheetModal 자체는 닫힘 애니메이션을 위해 항상 마운트돼 있지만, 폼은 열릴 때만 그려
            매번 새 상태로 시작한다(이전 입력이 남지 않게). */}
        {visible && (
          <EventForm
            mode="create"
            onCancel={close}
            onSaved={(created) => {
              close();
              router.push({ pathname: '/collection/[id]', params: { id: created.id } });
            }}
          />
        )}
      </ScrollView>
    </BottomSheetModal>
  );
}
