/**
 * 백엔드 API 계약 타입 (docs/05). 응답은 {success, data, error} 래퍼.
 * boolean 은 서버 직렬화 규칙상 isXxx. family_id 는 클라가 보내지 않는다(토큰 기반).
 */

export type ApiResponse<T> = {
  success: boolean;
  data: T | null;
  error: ApiError | null;
};

export type ApiError = {
  code: string;
  message: string;
};

export type PageResponse<T> = {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};

export type FamilyRole = 'PARENT' | 'CHILD';

/** 구성원 색(S2) — 가계부·일정에서 구성원을 구분하는 용도. 항상 8색 중 하나가 배정된다(`GET /family`). */
export type MemberColor = 'ORANGE' | 'AMBER' | 'VIOLET' | 'TEAL' | 'ROSE' | 'SKY' | 'LIME' | 'BROWN';

/** 4단계 공개범위 (docs/06). */
export type Visibility = 'PRIVATE' | 'SHARED_PERSONAL' | 'PARENTS' | 'FAMILY';

// ---- 인증 ----

export type PersonSummary = {
  id: number;
  name: string;
  familyId: number;
  role: FamilyRole;
};

export type LoginResponse = {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  person: PersonSummary;
};

export type TokenResponse = {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
};

export type MeResponse = {
  person: { id: number; name: string };
  family: { id: number; name: string };
  role: FamilyRole;
};

/** 앱 내부 정규화 사용자(로그인/me 응답을 한 형태로). */
export type Me = {
  personId: number;
  name: string;
  familyId: number;
  familyName?: string;
  role: FamilyRole;
};

// ---- 타임라인 (docs/05) ----

export type TimelineItemType = 'TRANSACTION' | 'SCHEDULE' | 'DIARY' | 'PHOTO';

export type TimelineItem = {
  type: TimelineItemType;
  id: number;
  /** 로컬 "HH:mm" — 시각 없는 종일/날짜 항목은 null. */
  time: string | null;
  /** 마스킹/비공개 시 null 로 내려올 수 있음 → UI 에서 플레이스홀더 처리. */
  title: string | null;
  /** TRANSACTION 금액(그 외 null). */
  amount: number | null;
  thumbnailUrl: string | null;
  /** PHOTO 항목의 촬영 시각(ISO). 그 외 null. */
  takenAt?: string | null;
  /** DIARY 항목의 사진 수(0 포함). 그 외 null. */
  photoCount?: number | null;
  /** DIARY 항목의 사진 최대 4장(촬영일 오름차순, null은 뒤). 그 외 null. */
  photos?: { id: number; url: string; takenAt: string | null }[] | null;
  /** [R-b V9] 작성자 Person.id. 거래·기록 행 옆 아바타에 쓴다. */
  createdBy?: number | null;
  /** [S8, UX-9] 코멘트 수. PHOTO 항목은 null. */
  commentCount?: number | null;
  /** [architecture/61 P2] PHOTO 항목 전용 — 그 사진이 연결된 일기 id(없으면 "기록 없음", null).
   * DIARY 타입 항목 "자신의" id(위 `id` 필드)와는 다른 필드다 — 혼동 금지. 그 외 타입은 항상 null. */
  diaryId?: number | null;
};

export type TimelineDay = {
  /** YYYY-MM-DD */
  date: string;
  items: TimelineItem[];
};

export type TimelineResponse = {
  days: TimelineDay[];
};
