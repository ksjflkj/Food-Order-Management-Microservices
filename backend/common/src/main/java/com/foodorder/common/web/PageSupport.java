package com.foodorder.common.web;

public final class PageSupport {
    public static final long DEFAULT_CURRENT = 1L;
    public static final long DEFAULT_SIZE = 10L;
    public static final long MAX_SIZE = 100L;

    private PageSupport() {
    }

    public static long current(Long current) {
        return current((Number) current);
    }

    public static long current(Number current) {
        return current == null || current.longValue() < 1 ? DEFAULT_CURRENT : current.longValue();
    }

    public static long size(Long size) {
        return size((Number) size);
    }

    public static long size(Number size) {
        return size == null || size.longValue() < 1 ? DEFAULT_SIZE : Math.min(size.longValue(), MAX_SIZE);
    }
}
