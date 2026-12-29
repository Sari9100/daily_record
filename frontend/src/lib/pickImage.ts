import { Platform } from 'react-native';

/**
 * 숨긴 `<input>`을 붙일 곳을 고른다. `document.body`에 바로 붙이면, 호출 지점이
 * `react-native-web`의 `Modal`(예: 이벤트 "빠른 추가" 시트) 안일 때 모달의
 * `ModalFocusTrap`이 "포커스가 모달 밖으로 나갔다"고 보고 `input.click()`이 준 포커스를
 * 즉시 모달 안으로 되돌려버려 — 그 결과 OS 선택창의 다중 선택이 깨진다(실사용 확인:
 * 이벤트 사진 추가에서만 재현, 모달 없는 화면에선 정상). 방금 누른(=포커스된) 버튼
 * 안에 붙이면 그 버튼이 모달 경계 안에 있을 때도 트랩 밖으로 포커스가 나가지 않는다.
 */
function pickInputHost(): HTMLElement {
  const active = document.activeElement;
  return active instanceof HTMLElement && active !== document.body ? active : document.body;
}

/**
 * 웹 파일 선택기로 이미지 1장 고르기. 네이티브는 추후 expo-image-picker 로 분기(현재 null).
 */
export function pickImageWeb(): Promise<File | null> {
  if (Platform.OS !== 'web' || typeof document === 'undefined') {
    return Promise.resolve(null);
  }
  return new Promise((resolve) => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = 'image/*';
    input.style.position = 'fixed';
    input.style.opacity = '0';
    input.style.pointerEvents = 'none';
    input.onchange = () => {
      const file = input.files && input.files[0] ? input.files[0] : null;
      input.parentNode?.removeChild(input);
      resolve(file);
    };
    pickInputHost().appendChild(input);
    input.click();
  });
}

/** [UX-6c P12] 웹 파일 선택기로 이미지 여러 장 한 번에 고르기(새 기록의 "＋ 사진"). 네이티브는 빈 배열. */
export function pickImagesWeb(): Promise<File[]> {
  if (Platform.OS !== 'web' || typeof document === 'undefined') {
    return Promise.resolve([]);
  }
  return new Promise((resolve) => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = 'image/*';
    input.multiple = true;
    input.style.position = 'fixed';
    input.style.opacity = '0';
    input.style.pointerEvents = 'none';
    input.onchange = () => {
      const files = input.files ? Array.from(input.files) : [];
      input.parentNode?.removeChild(input);
      resolve(files);
    };
    pickInputHost().appendChild(input);
    input.click();
  });
}
