/**
 * Below are the colors that are used in the app. The colors are defined in the light and dark mode.
 * There are many other ways to style your app. For example, [Nativewind](https://www.nativewind.dev/), [Tamagui](https://tamagui.dev/), [unistyles](https://reactnativeunistyles.vercel.app), etc.
 */

import '@/global.css';

import { Platform } from 'react-native';

import type { MemberColor } from '@/domain/types';

export const Colors = {
  light: {
    text: '#202124',
    background: '#ffffff',
    backgroundElement: '#F0F0F3',
    backgroundSelected: '#E0E1E6',
    textSecondary: '#60646C',
    textMuted: '#9aa0a6',
    border: '#dadce0',
    surfaceMuted: '#f1f3f4',
    primary: '#1a73e8',
    primarySurface: '#e8f0fe',
    danger: '#d93025',
    dangerSurface: '#fce8e6',
    success: '#188038',
    successSurface: '#e6f4ea',
    overlay: 'rgba(0,0,0,0.35)',
  },
  dark: {
    text: '#ffffff',
    background: '#000000',
    backgroundElement: '#212225',
    backgroundSelected: '#2E3135',
    textSecondary: '#B0B4BA',
    textMuted: '#8a8f98',
    border: '#3c4043',
    surfaceMuted: '#1c1d1f',
    primary: '#8ab4f8',
    primarySurface: '#1d2b3f',
    danger: '#f28b82',
    dangerSurface: '#3d2320',
    success: '#81c995',
    successSurface: '#1e3324',
    overlay: 'rgba(0,0,0,0.6)',
  },
} as const;

export const Radius = {
  sm: 8,
  md: 10,
  lg: 12,
  pill: 20,
} as const;

export type ThemeColor = keyof typeof Colors.light & keyof typeof Colors.dark;

/** 구성원 색(S2) — 설정 화면의 색 선택, 가계부 "○○이 씀" 등에서 참조. 라이트/다크별 배경·글자색. */
export const MemberPalette: Record<MemberColor, { light: { bg: string; text: string }; dark: { bg: string; text: string } }> = {
  ORANGE: { light: { bg: '#f47230', text: '#0b0b0b' }, dark: { bg: '#e76624', text: '#0b0b0b' } },
  AMBER: { light: { bg: '#f2a600', text: '#0b0b0b' }, dark: { bg: '#d28e05', text: '#0b0b0b' } },
  VIOLET: { light: { bg: '#6a4ce2', text: '#ffffff' }, dark: { bg: '#9887ef', text: '#0b0b0b' } },
  TEAL: { light: { bg: '#00b894', text: '#0b0b0b' }, dark: { bg: '#00a888', text: '#0b0b0b' } },
  // 임시값 — UX-8에서 확정
  ROSE: { light: { bg: '#e0588f', text: '#ffffff' }, dark: { bg: '#c94b7d', text: '#ffffff' } },
  // 임시값 — UX-8에서 확정
  SKY: { light: { bg: '#2e9fe0', text: '#0b0b0b' }, dark: { bg: '#4aace8', text: '#0b0b0b' } },
  // 임시값 — UX-8에서 확정
  LIME: { light: { bg: '#8bc34a', text: '#0b0b0b' }, dark: { bg: '#7cb342', text: '#0b0b0b' } },
  // 임시값 — UX-8에서 확정
  BROWN: { light: { bg: '#8d6e52', text: '#ffffff' }, dark: { bg: '#a9805f', text: '#ffffff' } },
};

export const Fonts = Platform.select({
  ios: {
    /** iOS `UIFontDescriptorSystemDesignDefault` */
    sans: 'system-ui',
    /** iOS `UIFontDescriptorSystemDesignSerif` */
    serif: 'ui-serif',
    /** iOS `UIFontDescriptorSystemDesignRounded` */
    rounded: 'ui-rounded',
    /** iOS `UIFontDescriptorSystemDesignMonospaced` */
    mono: 'ui-monospace',
  },
  default: {
    sans: 'normal',
    serif: 'serif',
    rounded: 'normal',
    mono: 'monospace',
  },
  web: {
    sans: 'var(--font-display)',
    serif: 'var(--font-serif)',
    rounded: 'var(--font-rounded)',
    mono: 'var(--font-mono)',
  },
});

export const Spacing = {
  half: 2,
  one: 4,
  two: 8,
  three: 16,
  four: 24,
  five: 32,
  six: 64,
} as const;

export const BottomTabInset = Platform.select({ ios: 50, android: 80 }) ?? 0;
export const MaxContentWidth = 800;
