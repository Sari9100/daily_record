/**
 * [UX-6c P13] JPEG의 EXIF에서 촬영일(벽시계 날짜, YYYY-MM-DD)만 읽는다. 패키지 없이 직접 파싱 —
 * 참고 구현은 `backend/.../photo/meta/PhotoMetaExtractor.java`(이쪽은 시각까지 Instant로 만들지만,
 * 프론트는 날짜만 있으면 되므로 타임존 변환 없이 EXIF 문자열의 날짜 부분만 그대로 쓴다).
 *
 * 절대 예외를 던지지 않는다 — JPEG가 아니거나 손상됐거나 태그가 없으면 전부 null.
 */

const MAX_SCAN_BYTES = 128 * 1024;
const MAX_IFD_ENTRIES = 1000;

const TYPE_ASCII = 2;
const TYPE_LONG = 4;

const TAG_DATETIME = 0x0132;
const TAG_EXIF_IFD_POINTER = 0x8769;
const TAG_DATETIME_ORIGINAL = 0x9003;

type IfdEntry = { type: number; count: number; fieldPos: number };

function looksLikeJpeg(view: DataView): boolean {
  return view.byteLength >= 2 && view.getUint8(0) === 0xff && view.getUint8(1) === 0xd8;
}

function isExifHeader(view: DataView, segStart: number, segContentLen: number): boolean {
  if (segContentLen < 6 || segStart + 6 > view.byteLength) return false;
  return (
    view.getUint8(segStart) === 0x45 && // E
    view.getUint8(segStart + 1) === 0x78 && // x
    view.getUint8(segStart + 2) === 0x69 && // i
    view.getUint8(segStart + 3) === 0x66 && // f
    view.getUint8(segStart + 4) === 0 &&
    view.getUint8(segStart + 5) === 0
  );
}

function readIfd(view: DataView, ifdPos: number, end: number, little: boolean): Map<number, IfdEntry> | null {
  if (ifdPos < 0 || ifdPos + 2 > end || ifdPos + 2 > view.byteLength) return null;
  const entryCount = view.getUint16(ifdPos, little);
  if (entryCount > MAX_IFD_ENTRIES) return null;
  const entriesStart = ifdPos + 2;
  const entriesEnd = entriesStart + entryCount * 12;
  if (entriesEnd > end || entriesEnd > view.byteLength) return null;

  const map = new Map<number, IfdEntry>();
  for (let i = 0; i < entryCount; i++) {
    const base = entriesStart + i * 12;
    const tag = view.getUint16(base, little);
    const type = view.getUint16(base + 2, little);
    const count = view.getUint32(base + 4, little);
    map.set(tag, { type, count, fieldPos: base + 8 });
  }
  return map;
}

function tagAscii(ifd: Map<number, IfdEntry>, tag: number, view: DataView, tiffStart: number, little: boolean): string | null {
  const e = ifd.get(tag);
  if (!e || e.type !== TYPE_ASCII || e.count <= 0 || e.count > 1024) return null;

  let strPos: number;
  if (e.count <= 4) {
    strPos = e.fieldPos;
  } else {
    if (e.fieldPos < 0 || e.fieldPos + 4 > view.byteLength) return null;
    strPos = tiffStart + view.getUint32(e.fieldPos, little);
  }
  if (strPos < 0 || strPos + e.count > view.byteLength) return null;

  let len = e.count;
  while (len > 0 && view.getUint8(strPos + len - 1) === 0) len--;
  let out = '';
  for (let i = 0; i < len; i++) out += String.fromCharCode(view.getUint8(strPos + i));
  return out;
}

/** TIFF 헤더(Exif\0\0 다음) → IFD0, 필요하면 ExifIFD까지 따라가 DateTimeOriginal → DateTime 순으로 읽는다. */
function parseTiff(view: DataView, tiffStart: number, end: number): string | null {
  if (tiffStart < 0 || tiffStart + 8 > end || tiffStart + 8 > view.byteLength) return null;

  const b0 = view.getUint8(tiffStart);
  const b1 = view.getUint8(tiffStart + 1);
  let little: boolean;
  if (b0 === 0x49 && b1 === 0x49) little = true; // "II"
  else if (b0 === 0x4d && b1 === 0x4d) little = false; // "MM"
  else return null;

  if (view.getUint16(tiffStart + 2, little) !== 0x002a) return null;

  const ifd0Offset = view.getUint32(tiffStart + 4, little);
  const ifd0Pos = tiffStart + ifd0Offset;
  if (ifd0Pos < tiffStart) return null;
  const ifd0 = readIfd(view, ifd0Pos, end, little);
  if (!ifd0) return null;

  const exifPointer = ifd0.get(TAG_EXIF_IFD_POINTER);
  if (exifPointer && exifPointer.type === TYPE_LONG && exifPointer.fieldPos + 4 <= view.byteLength) {
    const exifOffset = view.getUint32(exifPointer.fieldPos, little);
    const exifPos = tiffStart + exifOffset;
    if (exifPos >= tiffStart) {
      const exifIfd = readIfd(view, exifPos, end, little);
      const original = exifIfd && tagAscii(exifIfd, TAG_DATETIME_ORIGINAL, view, tiffStart, little);
      if (original) return original;
    }
  }
  return tagAscii(ifd0, TAG_DATETIME, view, tiffStart, little);
}

/** JPEG 마커를 훑어 APP1(Exif) 세그먼트를 찾는다. SOS(0xDA)를 만나면 중단(그 뒤는 압축 데이터). */
function findExifDateTimeRaw(view: DataView): string | null {
  const limit = Math.min(view.byteLength, MAX_SCAN_BYTES);
  let pos = 2; // SOI(FFD8) 다음부터
  while (pos + 4 <= limit) {
    if (view.getUint8(pos) !== 0xff) {
      pos++;
      continue;
    }
    const marker = view.getUint8(pos + 1);
    if (marker === 0xff) {
      pos++;
      continue;
    }
    if (marker === 0xd8 || marker === 0xd9 || marker === 0x01 || (marker >= 0xd0 && marker <= 0xd7)) {
      pos += 2;
      continue;
    }
    if (marker === 0xda) break;

    const segLen = view.getUint16(pos + 2, false);
    if (segLen < 2) break;
    const segStart = pos + 4;
    const segContentLen = segLen - 2;
    if (segContentLen < 0 || segStart + segContentLen > view.byteLength) break;

    if (marker === 0xe1 && isExifHeader(view, segStart, segContentLen)) {
      const raw = parseTiff(view, segStart + 6, view.byteLength);
      if (raw) return raw;
    }
    const next = pos + 2 + segLen;
    if (next <= pos) break; // 전진하지 않으면 중단(무한루프 방지)
    pos = next;
  }
  return null;
}

/** EXIF "YYYY:MM:DD HH:MM:SS" 문자열의 날짜 부분만 "YYYY-MM-DD"로. 형식이 아니거나 결측 관례값이면 null. */
function toLocalDate(raw: string | null): string | null {
  if (!raw) return null;
  const s = raw.trim();
  if (s.startsWith('0000:00:00')) return null; // 카메라 관례상의 결측 표시
  const m = /^(\d{4}):(\d{2}):(\d{2})/.exec(s);
  if (!m) return null;
  const dateStr = `${m[1]}-${m[2]}-${m[3]}`;
  return Number.isNaN(new Date(`${dateStr}T00:00:00`).getTime()) ? null : dateStr;
}

/** 파일 앞 128KB만 읽는다(EXIF는 파일 앞쪽에 있다) — 절대 예외를 던지지 않는다. */
export async function readExifDate(file: File): Promise<string | null> {
  try {
    const buf = await file.slice(0, MAX_SCAN_BYTES).arrayBuffer();
    const view = new DataView(buf);
    if (!looksLikeJpeg(view)) return null;
    return toLocalDate(findExifDateTimeRaw(view));
  } catch {
    return null;
  }
}
