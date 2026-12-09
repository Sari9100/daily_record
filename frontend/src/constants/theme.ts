/**
 * Below are the colors that are used in the app. The colors are defined in the light and dark mode.
 * There are many other ways to style your app. For example, [Nativewind](https://www.nativewind.dev/), [Tamagui](https://tamagui.dev/), [unistyles](https://reactnativeunistyles.vercel.app), etc.
 */

import '@/global.css';

import { Platform } from 'react-native';

import type { MemberColor } from '@/domain/types';

export const Colors = {
  light: {
    text: '#191919',
    background: '#f9f9f9',
    backgroundElement: '#e7e7e7',
    backgroundSelected: '#E0E1E6',
    textSecondary: '#666666',
    textMuted: '#8a8a8a',
    border: '#e7e7e7',
    surfaceMuted: '#f1f3f4',
    primary: '#1a6fd6',
    primarySurface: '#eaf3fe',
    danger: '#dc3c3d',
    dangerSurface: '#fce8e6',
    success: '#0aac23',
    successSurface: '#e6f4ea',
    overlay: 'rgba(0,0,0,0.45)',
    // 신규 (UX-1.5)
    surface: '#ffffff',
    grid: '#e7e7e7',
    ring: 'rgba(11,11,11,0.10)',
    base: '#c2c2c2',
    primaryInk: '#1757ac',
    dangerInk: '#b3261e',
    successInk: '#006c10',
    warn: '#fbb315',
    warnInk: '#8a5a00',
    // UX-3
    barContext: '#c9ccd1',
  },
  dark: {
    text: '#efefef',
    background: '#0b0b0b',
    backgroundElement: '#303030',
    backgroundSelected: '#2E3135',
    textSecondary: '#9c9c9c',
    textMuted: '#7a7a7a',
    border: '#303030',
    surfaceMuted: '#1c1d1f',
    primary: '#2272d8',
    primarySurface: '#1d2b3f',
    danger: '#dc3c3d',
    dangerSurface: '#3d2320',
    success: '#0aac23',
    successSurface: '#1e3324',
    overlay: 'rgba(0,0,0,0.6)',
    // 신규 (UX-1.5)
    surface: '#191919',
    grid: '#303030',
    ring: 'rgba(255,255,255,0.10)',
    base: '#474747',
    primaryInk: '#8ab4f8',
    dangerInk: '#f28b82',
    successInk: '#53c556',
    warn: '#fbb315',
    warnInk: '#fbb315',
    // UX-3
    barContext: '#4a4d52',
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
