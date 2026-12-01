package com.foodorder.seckill.service;

public record SeckillReservationResult(
        Status status,
        Long remainingStock,
        String existingSeckillNo,
        Long retryAfterMillis) {
    public enum Status {
        OK, ALREADY, NOT_WARMED, NOT_RUNNING, OUT_OF_STOCK,
        COOLDOWN, RETRY_LIMIT, UNKNOWN
    }

    public SeckillReservationResult(
            Status status, Long remainingStock, String existingSeckillNo) {
        this(status, remainingStock, existingSeckillNo, null);
    }

    public static SeckillReservationResult parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return unknown();
        }
        String[] parts = raw.split("\\|", 2);
        if (("OK".equals(parts[0]) || "ALREADY".equals(parts[0]))
                && (parts.length != 2 || parts[1].isBlank())) {
            return unknown();
        }
        try {
            return switch (parts[0]) {
                case "OK" -> new SeckillReservationResult(
                        Status.OK, Long.valueOf(parts[1]), null);
                case "ALREADY" -> new SeckillReservationResult(
                        Status.ALREADY, null, parts[1]);
                case "NOT_WARMED" -> new SeckillReservationResult(
                        Status.NOT_WARMED, null, null);
                case "NOT_RUNNING" -> new SeckillReservationResult(
                        Status.NOT_RUNNING, null, null);
                case "OUT_OF_STOCK" -> new SeckillReservationResult(
                        Status.OUT_OF_STOCK, null, null);
                case "COOLDOWN" -> new SeckillReservationResult(
                        Status.COOLDOWN, null, null, Long.valueOf(parts[1]));
                case "RETRY_LIMIT" -> new SeckillReservationResult(
                        Status.RETRY_LIMIT, null, null);
                default -> unknown();
            };
        } catch (NumberFormatException ex) {
            return unknown();
        }
    }

    private static SeckillReservationResult unknown() {
        return new SeckillReservationResult(Status.UNKNOWN, null, null);
    }
}
