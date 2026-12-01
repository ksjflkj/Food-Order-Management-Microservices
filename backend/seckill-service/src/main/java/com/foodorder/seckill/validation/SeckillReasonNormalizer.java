package com.foodorder.seckill.validation;

public final class SeckillReasonNormalizer {
    private SeckillReasonNormalizer() {
    }

    public static String normalize(String value) {
        if (value == null) return null;
        int start = 0;
        int end = value.length();
        while (start < end) {
            int codePoint = value.codePointAt(start);
            if (!isWhitespace(codePoint)) break;
            start += Character.charCount(codePoint);
        }
        while (end > start) {
            int codePoint = value.codePointBefore(end);
            if (!isWhitespace(codePoint)) break;
            end -= Character.charCount(codePoint);
        }
        return start == end ? null : value.substring(start, end);
    }

    public static int codePointLength(String normalized) {
        return normalized == null ? 0 : normalized.codePointCount(0, normalized.length());
    }

    private static boolean isWhitespace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }
}
