/**
 * 스탠바이 화면 전용 고정 팔레트(목업 기반, features/05_standby_redesign_carousel.md §1).
 * 기기의 라이트/다크 모드 설정과 무관하게 항상 이 어두운 톤을 유지한다 — 상시 거치 화면의
 * 고유한 시각 아이덴티티이기 때문에 앱의 일반 테마 시스템(useTheme)과 분리했다.
 */
export const StandbyColors = {
  background: '#08080A',
  card: '#191816',
  border: 'rgba(255,255,255,0.06)',
  divider: 'rgba(244,242,239,0.07)',
  text: '#F4F2EF',
  textSecondary: 'rgba(244,242,239,0.6)',
  textMuted: 'rgba(244,242,239,0.35)',
  accent: '#E86F4A',
  success: '#5FA88A',
  danger: '#E2574C',
  info: '#5B8DEF',
} as const;
