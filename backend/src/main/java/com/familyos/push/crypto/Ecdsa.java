package com.familyos.push.crypto;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.Arrays;

/**
 * ECDSA 서명 DER(ASN.1) ↔ JOSE raw r‖s 변환(architecture/45 P5). {@code java.security.Signature}
 * ("SHA256withECDSA")는 DER만 내고 검증도 DER만 받는데, VAPID(RFC 8292)의 JWS ES256은 raw r‖s
 * (P-256 기준 각 32바이트, RFC 7518 §3.4)를 요구한다 — 새 의존성 없이 직접 변환한다.
 */
public final class Ecdsa {

    private Ecdsa() {
    }

    /** DER {@code SEQUENCE{INTEGER r, INTEGER s}} → raw r‖s, 각 fieldSize 바이트(좌측 0패딩/초과분 절삭). */
    public static byte[] derToJose(byte[] der, int fieldSize) {
        int[] pos = {0};
        expectTag(der, pos, 0x30);
        readLength(der, pos); // SEQUENCE 길이 — 전체를 다 읽으므로 값 자체는 쓰지 않는다.
        byte[] r = readInteger(der, pos);
        byte[] s = readInteger(der, pos);
        byte[] out = new byte[fieldSize * 2];
        copyFixedLength(r, out, 0, fieldSize);
        copyFixedLength(s, out, fieldSize, fieldSize);
        return out;
    }

    /** raw r‖s(각 fieldSize 바이트) → DER {@code SEQUENCE{INTEGER r, INTEGER s}}. */
    public static byte[] joseToDer(byte[] jose, int fieldSize) {
        byte[] r = Arrays.copyOfRange(jose, 0, fieldSize);
        byte[] s = Arrays.copyOfRange(jose, fieldSize, fieldSize * 2);
        byte[] rEnc = encodeInteger(r);
        byte[] sEnc = encodeInteger(s);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(rEnc);
        body.writeBytes(sEnc);
        byte[] bodyBytes = body.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x30);
        writeLength(out, bodyBytes.length);
        out.writeBytes(bodyBytes);
        return out.toByteArray();
    }

    private static void expectTag(byte[] der, int[] pos, int tag) {
        if ((der[pos[0]] & 0xFF) != tag) {
            throw new IllegalArgumentException("예상한 DER 태그가 아닙니다: " + tag);
        }
        pos[0]++;
    }

    private static int readLength(byte[] der, int[] pos) {
        int first = der[pos[0]++] & 0xFF;
        if ((first & 0x80) == 0) {
            return first;
        }
        int numBytes = first & 0x7F;
        int len = 0;
        for (int i = 0; i < numBytes; i++) {
            len = (len << 8) | (der[pos[0]++] & 0xFF);
        }
        return len;
    }

    private static byte[] readInteger(byte[] der, int[] pos) {
        expectTag(der, pos, 0x02);
        int len = readLength(der, pos);
        byte[] value = Arrays.copyOfRange(der, pos[0], pos[0] + len);
        pos[0] += len;
        int start = 0;
        while (start < value.length - 1 && value[start] == 0x00 && (value[start + 1] & 0x80) == 0) {
            start++;
        }
        return Arrays.copyOfRange(value, start, value.length);
    }

    private static byte[] encodeInteger(byte[] raw) {
        int start = 0;
        while (start < raw.length - 1 && raw[start] == 0x00) {
            start++;
        }
        byte[] trimmed = Arrays.copyOfRange(raw, start, raw.length);
        boolean needsPad = (trimmed[0] & 0x80) != 0;
        byte[] value = needsPad ? prepend(trimmed) : trimmed;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x02);
        writeLength(out, value.length);
        out.writeBytes(value);
        return out.toByteArray();
    }

    private static byte[] prepend(byte[] arr) {
        byte[] out = new byte[arr.length + 1];
        out[0] = 0x00;
        System.arraycopy(arr, 0, out, 1, arr.length);
        return out;
    }

    private static void writeLength(ByteArrayOutputStream out, int length) {
        if (length < 0x80) {
            out.write(length);
            return;
        }
        byte[] lenBytes = BigInteger.valueOf(length).toByteArray();
        int i = 0;
        while (i < lenBytes.length - 1 && lenBytes[i] == 0x00) {
            i++;
        }
        byte[] trimmed = Arrays.copyOfRange(lenBytes, i, lenBytes.length);
        out.write(0x80 | trimmed.length);
        out.writeBytes(trimmed);
    }

    private static void copyFixedLength(byte[] src, byte[] dest, int destOffset, int length) {
        if (src.length == length) {
            System.arraycopy(src, 0, dest, destOffset, length);
        } else if (src.length > length) {
            System.arraycopy(src, src.length - length, dest, destOffset, length);
        } else {
            System.arraycopy(src, 0, dest, destOffset + (length - src.length), src.length);
        }
    }
}
