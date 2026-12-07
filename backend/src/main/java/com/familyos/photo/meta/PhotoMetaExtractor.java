package com.familyos.photo.meta;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 사진 바이트에서 크기(width/height)와 EXIF 촬영 시각을 직접 파싱한다. 외부 라이브러리 없음(JDK {@code ImageIO}
 * + 직접 구현한 JPEG/TIFF 파서). 설계: {@code docs/02-db-design.md}, 실행 스펙
 * {@code architecture/21_execution_spec_ra_photo_taken_at.md} §1.2.
 *
 * <p><b>절대 예외를 던지지 않는다</b> — 어떤 입력(빈 배열·임의 바이트·잘린 파일)에도 {@link #extract}는
 * 정상 반환하며, 실패 시 전부 null 인 {@link PhotoMeta}를 돌려주고 {@code debug} 로그만 남긴다.
 * 메타 추출 실패가 업로드 실패로 이어지면 안 되기 때문이다.
 */
@Component
public class PhotoMetaExtractor {

    private static final Logger log = LoggerFactory.getLogger(PhotoMetaExtractor.class);

    /** EXIF 는 파일 앞쪽에 있다 — 마커 스캔은 이 범위까지만 본다. */
    private static final int MAX_SCAN_BYTES = 256 * 1024;
    /** IFD 항목 수 상한 — 손상 파일의 과도한 루프/메모리 방지. */
    private static final int MAX_IFD_ENTRIES = 1000;

    private static final int TYPE_ASCII = 2;
    private static final int TYPE_SHORT = 3;
    private static final int TYPE_LONG = 4;

    private static final int TAG_ORIENTATION = 0x0112;
    private static final int TAG_DATETIME = 0x0132;
    private static final int TAG_EXIF_IFD_POINTER = 0x8769;
    private static final int TAG_DATETIME_ORIGINAL = 0x9003;
    private static final int TAG_OFFSET_TIME_ORIGINAL = 0x9011;

    private static final DateTimeFormatter EXIF_DATETIME_FORMAT = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss");
    private static final Instant MIN_VALID_TAKEN_AT = Instant.parse("1990-01-01T00:00:00Z");

    /** 추출 실패해도 절대 예외를 던지지 않는다 — 실패 시 {@link PhotoMeta#EMPTY}(디버그 로그만). */
    public PhotoMeta extract(byte[] content, @Nullable String mimeType, ZoneId fallbackZone) {
        try {
            int[] size = readSize(content);
            Integer width = size[0] < 0 ? null : size[0];
            Integer height = size[1] < 0 ? null : size[1];

            Instant takenAt = null;
            Integer orientation = null;
            if (looksLikeJpeg(content)) {
                ExifData exif = parseExif(content);
                if (exif != null) {
                    orientation = exif.orientation;
                    takenAt = resolveTakenAt(exif, fallbackZone);
                }
            }
            if (width != null && height != null && isSwapOrientation(orientation)) {
                Integer swapped = width;
                width = height;
                height = swapped;
            }
            return new PhotoMeta(takenAt, width, height);
        } catch (Exception e) {
            // 안전망 — 명시적 범위검사를 우선하지만, 혹시 놓친 경로가 있어도 업로드를 막지 않는다.
            log.debug("사진 메타 추출 실패 - 빈 메타로 대체: {}", e.toString());
            return PhotoMeta.EMPTY;
        }
    }

    private boolean isSwapOrientation(@Nullable Integer orientation) {
        return orientation != null && orientation >= 5 && orientation <= 8;
    }

    // ---- 크기 (ImageIO, 헤더만) ----

    /** @return {width, height}, 못 읽으면 각각 -1. */
    private int[] readSize(byte[] content) {
        if (content.length == 0) {
            return new int[]{-1, -1};
        }
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            if (iis == null) {
                return new int[]{-1, -1};
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                return new int[]{-1, -1}; // WebP/HEIC 등 JDK 미지원 포맷
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            log.debug("이미지 크기 읽기 실패: {}", e.toString());
            return new int[]{-1, -1};
        }
    }

    private boolean looksLikeJpeg(byte[] c) {
        return c.length >= 2 && (c[0] & 0xFF) == 0xFF && (c[1] & 0xFF) == 0xD8;
    }

    // ---- JPEG 마커 스캔 → APP1(Exif) 세그먼트 탐색 ----

    private @Nullable ExifData parseExif(byte[] c) {
        int limit = Math.min(c.length, MAX_SCAN_BYTES);
        int pos = 2; // SOI(FFD8) 다음부터
        while (pos + 4 <= limit) {
            if ((c[pos] & 0xFF) != 0xFF) {
                pos++; // 마커 동기화 실패 — 한 바이트씩 전진하며 재탐색
                continue;
            }
            int marker = c[pos + 1] & 0xFF;
            if (marker == 0xFF) {
                pos++; // fill byte
                continue;
            }
            if (marker == 0xD8 || marker == 0xD9 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                pos += 2; // 길이 필드 없는 마커(SOI/EOI/TEM/RSTn)
                continue;
            }
            if (marker == 0xDA) {
                break; // SOS — 메타데이터 끝, 압축 데이터 시작
            }
            int segLen = ((c[pos + 2] & 0xFF) << 8) | (c[pos + 3] & 0xFF);
            if (segLen < 2) {
                break; // 손상 — 길이 필드는 최소 자기 자신(2바이트)을 포함해야 함
            }
            int segStart = pos + 4;
            int segContentLen = segLen - 2;
            if (segContentLen < 0 || segStart + segContentLen > c.length) {
                break; // 범위 초과 — 손상 파일
            }
            if (marker == 0xE1 && isExifHeader(c, segStart, segContentLen)) {
                ExifData data = parseTiff(c, segStart + 6, c.length);
                if (data != null) {
                    return data;
                }
            }
            int next = pos + 2 + segLen;
            if (next <= pos) {
                break; // 안전장치 — 전진하지 않으면 중단(무한루프 방지)
            }
            pos = next;
        }
        return null;
    }

    private boolean isExifHeader(byte[] c, int segStart, int segContentLen) {
        if (segContentLen < 6) {
            return false;
        }
        return c[segStart] == 'E' && c[segStart + 1] == 'x' && c[segStart + 2] == 'i'
                && c[segStart + 3] == 'f' && c[segStart + 4] == 0 && c[segStart + 5] == 0;
    }

    // ---- TIFF 구조 (Exif\0\0 다음) ----

    private @Nullable ExifData parseTiff(byte[] c, int tiffStart, int end) {
        if (tiffStart < 0 || tiffStart + 8 > end || tiffStart + 8 > c.length) {
            return null;
        }
        boolean little;
        if (c[tiffStart] == 'I' && c[tiffStart + 1] == 'I') {
            little = true;
        } else if (c[tiffStart] == 'M' && c[tiffStart + 1] == 'M') {
            little = false;
        } else {
            return null;
        }
        int magic = readU16(c, tiffStart + 2, little);
        if (magic != 0x002A) {
            return null;
        }
        long ifd0OffsetL = readU32(c, tiffStart + 4, little);
        int ifd0Pos = tiffStart + (int) ifd0OffsetL;
        if (ifd0OffsetL < 0 || ifd0OffsetL > Integer.MAX_VALUE || ifd0Pos < tiffStart) {
            return null;
        }
        Map<Integer, IfdEntry> ifd0 = readIfd(c, ifd0Pos, end, little);
        if (ifd0 == null) {
            return null;
        }

        ExifData data = new ExifData();
        data.orientation = tagShort(ifd0, TAG_ORIENTATION, c, little);
        data.dateTime = tagAscii(ifd0, TAG_DATETIME, c, tiffStart, little);

        Long exifIfdOffset = tagLong(ifd0, TAG_EXIF_IFD_POINTER, c, little);
        if (exifIfdOffset != null) {
            int exifPos = tiffStart + exifIfdOffset.intValue();
            if (exifIfdOffset >= 0 && exifPos >= tiffStart) {
                Map<Integer, IfdEntry> exifIfd = readIfd(c, exifPos, end, little);
                if (exifIfd != null) {
                    data.dateTimeOriginal = tagAscii(exifIfd, TAG_DATETIME_ORIGINAL, c, tiffStart, little);
                    data.offsetTimeOriginal = tagAscii(exifIfd, TAG_OFFSET_TIME_ORIGINAL, c, tiffStart, little);
                }
            }
        }
        return data;
    }

    private @Nullable Map<Integer, IfdEntry> readIfd(byte[] c, int ifdPos, int end, boolean little) {
        if (ifdPos < 0 || ifdPos + 2 > end || ifdPos + 2 > c.length) {
            return null;
        }
        int entryCount = readU16(c, ifdPos, little);
        if (entryCount < 0 || entryCount > MAX_IFD_ENTRIES) {
            return null;
        }
        int entriesStart = ifdPos + 2;
        int entriesEnd = entriesStart + entryCount * 12;
        if (entriesEnd > end || entriesEnd > c.length) {
            return null;
        }
        Map<Integer, IfdEntry> map = new HashMap<>();
        for (int i = 0; i < entryCount; i++) {
            int base = entriesStart + i * 12;
            int tag = readU16(c, base, little);
            int type = readU16(c, base + 2, little);
            long count = readU32(c, base + 4, little);
            int fieldPos = base + 8;
            map.put(tag, new IfdEntry(type, count, fieldPos));
        }
        return map;
    }

    private @Nullable Integer tagShort(Map<Integer, IfdEntry> ifd, int tag, byte[] c, boolean little) {
        IfdEntry e = ifd.get(tag);
        if (e == null || e.type != TYPE_SHORT) {
            return null;
        }
        if (e.fieldPos < 0 || e.fieldPos + 2 > c.length) {
            return null;
        }
        return readU16(c, e.fieldPos, little);
    }

    private @Nullable Long tagLong(Map<Integer, IfdEntry> ifd, int tag, byte[] c, boolean little) {
        IfdEntry e = ifd.get(tag);
        if (e == null || e.type != TYPE_LONG) {
            return null;
        }
        if (e.fieldPos < 0 || e.fieldPos + 4 > c.length) {
            return null;
        }
        return readU32(c, e.fieldPos, little);
    }

    private @Nullable String tagAscii(Map<Integer, IfdEntry> ifd, int tag, byte[] c, int tiffStart, boolean little) {
        IfdEntry e = ifd.get(tag);
        if (e == null || e.type != TYPE_ASCII) {
            return null;
        }
        if (e.count <= 0 || e.count > 1024) {
            return null; // 비정상적으로 긴 문자열 — 손상으로 간주
        }
        int len = (int) e.count;
        int strPos;
        if (e.count <= 4) {
            strPos = e.fieldPos; // inline
        } else {
            if (e.fieldPos < 0 || e.fieldPos + 4 > c.length) {
                return null;
            }
            long offsetL = readU32(c, e.fieldPos, little);
            if (offsetL < 0 || offsetL > Integer.MAX_VALUE) {
                return null;
            }
            strPos = tiffStart + (int) offsetL;
        }
        if (strPos < 0 || strPos + len > c.length) {
            return null;
        }
        int actualLen = len;
        while (actualLen > 0 && c[strPos + actualLen - 1] == 0) {
            actualLen--;
        }
        return new String(c, strPos, actualLen, StandardCharsets.US_ASCII);
    }

    private static int readU16(byte[] c, int pos, boolean little) {
        int b0 = c[pos] & 0xFF;
        int b1 = c[pos + 1] & 0xFF;
        return little ? (b1 << 8) | b0 : (b0 << 8) | b1;
    }

    private static long readU32(byte[] c, int pos, boolean little) {
        long b0 = c[pos] & 0xFF;
        long b1 = c[pos + 1] & 0xFF;
        long b2 = c[pos + 2] & 0xFF;
        long b3 = c[pos + 3] & 0xFF;
        return little ? (b3 << 24) | (b2 << 16) | (b1 << 8) | b0 : (b0 << 24) | (b1 << 16) | (b2 << 8) | b3;
    }

    // ---- 촬영 시각 조립 + 타당성 검사 ----

    private @Nullable Instant resolveTakenAt(ExifData exif, ZoneId fallbackZone) {
        String raw = exif.dateTimeOriginal != null ? exif.dateTimeOriginal : exif.dateTime;
        LocalDateTime ldt = parseExifDateTime(raw);
        if (ldt == null) {
            return null;
        }
        ZoneOffset offset = parseOffset(exif.offsetTimeOriginal);
        Instant instant = offset != null ? ldt.toInstant(offset) : ldt.atZone(fallbackZone).toInstant();
        return isValidTakenAt(instant) ? instant : null;
    }

    private @Nullable LocalDateTime parseExifDateTime(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.length() < 19) {
            return null;
        }
        // "0000:00:00 ..." 같은 카메라 관례상의 빈 값 — 포맷 오류가 아니라 흔한 결측 표시이므로 먼저 걸러낸다.
        if (s.startsWith("0000:00:00")) {
            return null;
        }
        try {
            return LocalDateTime.parse(s, EXIF_DATETIME_FORMAT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private @Nullable ZoneOffset parseOffset(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return ZoneOffset.of(raw.trim());
        } catch (DateTimeException e) {
            return null;
        }
    }

    private boolean isValidTakenAt(Instant instant) {
        Instant max = Instant.now().plus(1, ChronoUnit.DAYS);
        return !instant.isBefore(MIN_VALID_TAKEN_AT) && !instant.isAfter(max);
    }

    /** IFD0/ExifIFD 에서 읽은 관심 태그 값(파싱된 상태). */
    private static final class ExifData {
        @Nullable Integer orientation;
        @Nullable String dateTime;
        @Nullable String dateTimeOriginal;
        @Nullable String offsetTimeOriginal;
    }

    /** IFD 엔트리(태그 제외 — map 의 key 가 태그). */
    private record IfdEntry(int type, long count, int fieldPos) {
    }
}
