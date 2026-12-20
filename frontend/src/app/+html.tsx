import { ScrollViewStyleReset } from 'expo-router/html';
import { type PropsWithChildren } from 'react';

/**
 * [N-W P1, architecture/44] Expo Router 루트 HTML. 지금까지는 이 파일이 없어 Expo 기본 템플릿을
 * 그대로 썼다(`charSet`·`viewport`·`X-UA-Compatible`·`ScrollViewStyleReset`) — 그 내용은 그대로 두고,
 * iPhone 홈 화면 앱(PWA)에 필요한 메타 태그·매니페스트·아이콘 링크만 추가한다.
 *
 * `theme-color`의 두 값은 `constants/theme.ts`의 `Colors.light.background`/`Colors.dark.background`
 * 와 같다(이 파일은 서버에서 한 번 렌더되는 정적 HTML이라 테마 토큰을 직접 import하지 않고 값만 복사).
 *
 * viewport에 `viewport-fit=cover`는 넣지 않는다 — 넣으면 화면이 상태바 아래까지 올라가 안전 영역
 * 처리가 추가로 필요해진다(P1).
 */

/**
 * [UX-B B5 ①, architecture/48] 번들이 실행되기 전에 viewport 메타를 고쳐 첫 렌더부터 올바른 폭이
 * 되게 한다. [HF-2 Z1·Z2, architecture/49] 휴대폰 웹이면 배율과 상관없이 `maximum-scale`을 붙여
 * iOS의 입력칸 자동 확대를 막는다. `lib/displayScale.ts`의 `computeViewport`(B4·Z1)를 문자열로
 * 옮긴 사본이다 — 로직을 바꿀 때는 그 파일도 반드시 같이 고친다(그 파일이 단일 진실 원천).
 */
const INLINE_DISPLAY_SCALE_SCRIPT = `(function () {
  try {
    var KEY = 'familyos.displayScale';
    var VALUES = { normal: 1, large: 1.15, xlarge: 1.3 };
    var DEFAULT_KEY = 'large';
    var DEFAULT_VIEWPORT = 'width=device-width, initial-scale=1, shrink-to-fit=no';
    var MOBILE_SHORT_SIDE_MAX = 640;

    var raw = null;
    try { raw = window.localStorage.getItem(KEY); } catch (e) {}
    var key = (raw === 'normal' || raw === 'large' || raw === 'xlarge') ? raw : DEFAULT_KEY;
    var scale = VALUES[key];

    var pathname = window.location.pathname;
    var content = DEFAULT_VIEWPORT;
    if (pathname !== '/standby') {
      var w = window.screen.width;
      var h = window.screen.height;
      var shortSide = Math.min(w, h);
      if (shortSide < MOBILE_SHORT_SIDE_MAX) {
        if (scale === 1) {
          content = 'width=device-width, initial-scale=1, maximum-scale=1, shrink-to-fit=no';
        } else {
          var longSide = Math.max(w, h);
          var landscape = !!(window.matchMedia && window.matchMedia('(orientation: landscape)').matches);
          var deviceWidth = landscape ? longSide : shortSide;
          content = 'width=' + Math.round(deviceWidth / scale) + ', initial-scale=' + scale + ', maximum-scale=' + scale + ', shrink-to-fit=no';
        }
      }
    }
    var meta = document.querySelector('meta[name="viewport"]');
    if (meta) meta.setAttribute('content', content);
  } catch (e) {}
})();`;

export default function Root({ children }: PropsWithChildren) {
  return (
    <html lang="ko">
      <head>
        <meta charSet="utf-8" />
        <meta httpEquiv="X-UA-Compatible" content="IE=edge" />
        <meta name="viewport" content="width=device-width, initial-scale=1, shrink-to-fit=no" />
        <script dangerouslySetInnerHTML={{ __html: INLINE_DISPLAY_SCALE_SCRIPT }} />

        {/* [P1] iPhone "홈 화면에 추가" — 주소창 없는 전체 화면(standalone)으로 실행한다. */}
        <meta name="apple-mobile-web-app-capable" content="yes" />
        <meta name="mobile-web-app-capable" content="yes" />
        <meta name="apple-mobile-web-app-title" content="Family OS" />
        {/* black-translucent는 쓰지 않는다 — 안전 영역 처리가 더 필요해진다. */}
        <meta name="apple-mobile-web-app-status-bar-style" content="default" />
        <meta name="theme-color" media="(prefers-color-scheme: light)" content="#f9f9f9" />
        <meta name="theme-color" media="(prefers-color-scheme: dark)" content="#0b0b0b" />
        <link rel="manifest" href="/manifest.json" />
        <link rel="apple-touch-icon" href="/apple-touch-icon.png" />

        <ScrollViewStyleReset />
      </head>
      <body>{children}</body>
    </html>
  );
}
