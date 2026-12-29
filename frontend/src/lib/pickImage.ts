import { Platform } from 'react-native';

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
      document.body.removeChild(input);
      resolve(file);
    };
    document.body.appendChild(input);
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
      document.body.removeChild(input);
      resolve(files);
    };
    document.body.appendChild(input);
    input.click();
  });
}
