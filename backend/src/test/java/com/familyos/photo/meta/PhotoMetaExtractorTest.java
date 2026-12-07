package com.familyos.photo.meta;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link PhotoMetaExtractor} — EXIF 를 외부 샘플 파일 없이, 테스트 안에서 직접 바이트를 만들어 검증한다
 * (실행 스펙 §3.1). {@code ImageIO} 로 작은 진짜 JPEG/PNG 를 만들고, 그 뒤에 직접 만든 APP1(Exif) TIFF
 * 세그먼트를 SOI 뒤에 끼워 넣어 파서가 보는 바이트를 완전히 통제한다.
 */
class PhotoMetaExtractorTest {

    private final PhotoMetaExtractor extractor = new PhotoMetaExtractor();

    // ==== 테스트 픽스처 빌더 ====

    private static byte[] baselineJpeg(int width, int height) throws IOException {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    private static byte[] basicPng(int width, int height) throws IOException {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static void writeU16(ByteArrayOutputStream out, int v, boolean little) {
        int b0 = v & 0xFF;
        int b1 = (v >> 8) & 0xFF;
        if (little) {
            out.write(b0);
            out.write(b1);
        } else {
            out.write(b1);
            out.write(b0);
        }
    }

    private static void writeU32(ByteArrayOutputStream out, long v, boolean little) {
        int b0 = (int) (v & 0xFF);
        int b1 = (int) ((v >> 8) & 0xFF);
        int b2 = (int) ((v >> 16) & 0xFF);
        int b3 = (int) ((v >> 24) & 0xFF);
        if (little) {
            out.write(b0);
            out.write(b1);
            out.write(b2);
            out.write(b3);
        } else {
            out.write(b3);
            out.write(b2);
            out.write(b1);
            out.write(b0);
        }
    }

    private static void writeAsciiPadded(ByteArrayOutputStream out, String s, int fieldLen) {
        byte[] b = s.getBytes(StandardCharsets.US_ASCII);
        int copyLen = Math.min(b.length, fieldLen);
        out.write(b, 0, copyLen);
        for (int i = copyLen; i < fieldLen; i++) {
            out.write(0);
        }
    }

    /** "Exif\0\0" + TIFF 구조(IFD0 [+ExifIFD]) 바이트를 직접 조립한다. 오프셋은 손으로 계산. */
    private static byte[] buildExifTiff(boolean little, @Nullable Integer orientation,
                                         @Nullable String ifd0DateTime, @Nullable String dateTimeOriginal,
                                         @Nullable String offsetTimeOriginal) {
        boolean hasExifIfd = dateTimeOriginal != null || offsetTimeOriginal != null;

        int ifd0Offset = 8; // TIFF 헤더(byte order 2 + magic 2 + ifd0offset 4) 바로 뒤
        int ifd0EntryCount = (orientation != null ? 1 : 0) + (ifd0DateTime != null ? 1 : 0) + (hasExifIfd ? 1 : 0);
        int afterIfd0 = ifd0Offset + 2 + ifd0EntryCount * 12 + 4;

        int cursor = afterIfd0;
        Integer ifd0DateTimeOffset = null;
        if (ifd0DateTime != null) {
            ifd0DateTimeOffset = cursor;
            cursor += 20;
        }

        Integer exifIfdOffset = null;
        Integer dtoOffset = null;
        Integer otoOffset = null;
        int exifEntryCount = 0;
        if (hasExifIfd) {
            exifIfdOffset = cursor;
            exifEntryCount = (dateTimeOriginal != null ? 1 : 0) + (offsetTimeOriginal != null ? 1 : 0);
            cursor = exifIfdOffset + 2 + exifEntryCount * 12 + 4;
            if (dateTimeOriginal != null) {
                dtoOffset = cursor;
                cursor += 20;
            }
            if (offsetTimeOriginal != null) {
                otoOffset = cursor;
                cursor += 7;
            }
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (little) {
            out.write('I');
            out.write('I');
        } else {
            out.write('M');
            out.write('M');
        }
        writeU16(out, 0x002A, little);
        writeU32(out, ifd0Offset, little);

        // IFD0
        writeU16(out, ifd0EntryCount, little);
        if (orientation != null) {
            writeU16(out, 0x0112, little);
            writeU16(out, 3, little); // SHORT
            writeU32(out, 1, little);
            writeU16(out, orientation, little);
            writeU16(out, 0, little); // 4바이트 필드의 나머지 패딩
        }
        if (ifd0DateTime != null) {
            writeU16(out, 0x0132, little);
            writeU16(out, 2, little); // ASCII
            writeU32(out, 20, little);
            writeU32(out, ifd0DateTimeOffset, little);
        }
        if (hasExifIfd) {
            writeU16(out, 0x8769, little);
            writeU16(out, 4, little); // LONG
            writeU32(out, 1, little);
            writeU32(out, exifIfdOffset, little);
        }
        writeU32(out, 0, little); // IFD0 다음 IFD 오프셋 없음

        if (ifd0DateTime != null) {
            writeAsciiPadded(out, ifd0DateTime, 20);
        }

        if (hasExifIfd) {
            writeU16(out, exifEntryCount, little);
            if (dateTimeOriginal != null) {
                writeU16(out, 0x9003, little);
                writeU16(out, 2, little);
                writeU32(out, 20, little);
                writeU32(out, dtoOffset, little);
            }
            if (offsetTimeOriginal != null) {
                writeU16(out, 0x9011, little);
                writeU16(out, 2, little);
                writeU32(out, 7, little);
                writeU32(out, otoOffset, little);
            }
            writeU32(out, 0, little);

            if (dateTimeOriginal != null) {
                writeAsciiPadded(out, dateTimeOriginal, 20);
            }
            if (offsetTimeOriginal != null) {
                writeAsciiPadded(out, offsetTimeOriginal, 7);
            }
        }

        return out.toByteArray();
    }

    private static byte[] buildApp1Segment(byte[] tiffContent) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF);
        out.write(0xE1);
        int segLen = 2 + 6 + tiffContent.length;
        out.write((segLen >> 8) & 0xFF);
        out.write(segLen & 0xFF);
        out.write('E');
        out.write('x');
        out.write('i');
        out.write('f');
        out.write(0);
        out.write(0);
        out.write(tiffContent, 0, tiffContent.length);
        return out.toByteArray();
    }

    private static byte[] spliceApp1AfterSoi(byte[] baselineJpeg, byte[] app1Segment) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(baselineJpeg, 0, 2); // SOI(FFD8)
        out.write(app1Segment, 0, app1Segment.length);
        out.write(baselineJpeg, 2, baselineJpeg.length - 2);
        return out.toByteArray();
    }

    private static byte[] jpegWithExif(int width, int height, boolean little, @Nullable Integer orientation,
                                        @Nullable String ifd0DateTime, @Nullable String dateTimeOriginal,
                                        @Nullable String offsetTimeOriginal) throws IOException {
        byte[] base = baselineJpeg(width, height);
        byte[] tiff = buildExifTiff(little, orientation, ifd0DateTime, dateTimeOriginal, offsetTimeOriginal);
        return spliceApp1AfterSoi(base, buildApp1Segment(tiff));
    }

    // ==== 테스트 ====

    @Test
    void dateTimeOriginal과_offset이_있으면_정확한_Instant를_만든다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, null, null, "2026:06:19 10:30:00", "+09:00");

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isEqualTo(Instant.parse("2026-06-19T01:30:00Z"));
        assertThat(meta.width()).isEqualTo(4);
        assertThat(meta.height()).isEqualTo(3);
    }

    @Test
    void offset이_없으면_대체ZoneId_Asia_Seoul을_쓴다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, null, null, "2026:06:19 10:30:00", null);

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("Asia/Seoul"));

        assertThat(meta.takenAt()).isEqualTo(Instant.parse("2026-06-19T01:30:00Z")); // Seoul = UTC+9
    }

    @Test
    void offset이_없으면_대체ZoneId_UTC로_해석한다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, null, null, "2026:06:19 10:30:00", null);

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isEqualTo(Instant.parse("2026-06-19T10:30:00Z"));
    }

    @Test
    void little_endian_TIFF를_읽는다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, null, null, "2026:01:02 03:04:05", "+00:00");

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isEqualTo(Instant.parse("2026-01-02T03:04:05Z"));
    }

    @Test
    void big_endian_TIFF를_읽는다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, false, null, null, "2026:01:02 03:04:05", "+00:00");

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isEqualTo(Instant.parse("2026-01-02T03:04:05Z"));
    }

    @Test
    void dateTimeOriginal_없고_IFD0_DateTime만_있으면_그것을_쓴다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, null, "2025:01:02 03:04:05", null, null);

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isEqualTo(Instant.parse("2025-01-02T03:04:05Z"));
    }

    @Test
    void orientation_6이면_width_height를_바꾼다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, 6, null, null, null);

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.width()).isEqualTo(3);
        assertThat(meta.height()).isEqualTo(4);
    }

    @Test
    void orientation이_없으면_원래_크기_그대로다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, null, null, null, null);

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.width()).isEqualTo(4);
        assertThat(meta.height()).isEqualTo(3);
        assertThat(meta.takenAt()).isNull();
    }

    @Test
    void exif_세그먼트가_전혀_없으면_takenAt은_null이고_크기는_읽힌다() throws IOException {
        byte[] jpeg = baselineJpeg(5, 2);

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isNull();
        assertThat(meta.width()).isEqualTo(5);
        assertThat(meta.height()).isEqualTo(2);
    }

    @Test
    void x1980년은_타당성검사에서_null이_된다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, null, null, "1980:01:01 00:00:00", "+00:00");

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isNull();
    }

    @Test
    void 미래_날짜는_null이_된다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, null, null, "2099:01:01 00:00:00", "+00:00");

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isNull();
    }

    @Test
    void 전부_0인_날짜는_null이_된다() throws IOException {
        byte[] jpeg = jpegWithExif(4, 3, true, null, null, "0000:00:00 00:00:00", null);

        PhotoMeta meta = extractor.extract(jpeg, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isNull();
    }

    @Test
    void 잘린_바이트는_예외없이_빈_메타를_반환한다() {
        byte[] truncated = new byte[]{(byte) 0xFF, (byte) 0xD8, 0x01, 0x02, 0x03};

        PhotoMeta meta = extractor.extract(truncated, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isNull();
        assertThat(meta.width()).isNull();
        assertThat(meta.height()).isNull();
    }

    @Test
    void 빈_배열은_예외없이_빈_메타를_반환한다() {
        PhotoMeta meta = extractor.extract(new byte[0], "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta).isEqualTo(PhotoMeta.EMPTY);
    }

    @Test
    void 임의_바이트도_예외없이_빈_메타를_반환한다() {
        byte[] random = new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, -1, -2, 127, -128};

        PhotoMeta meta = extractor.extract(random, "image/jpeg", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isNull();
        assertThat(meta.width()).isNull();
        assertThat(meta.height()).isNull();
    }

    @Test
    void png은_크기만_읽고_takenAt은_null이다() throws IOException {
        byte[] png = basicPng(6, 7);

        PhotoMeta meta = extractor.extract(png, "image/png", ZoneId.of("UTC"));

        assertThat(meta.takenAt()).isNull();
        assertThat(meta.width()).isEqualTo(6);
        assertThat(meta.height()).isEqualTo(7);
    }
}
