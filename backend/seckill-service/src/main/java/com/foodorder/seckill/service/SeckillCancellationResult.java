package com.foodorder.seckill.service;

public record SeckillCancellationResult(Status status, Integer cancellationCount) {
    public enum Status {
        REOPENED,
        ALREADY_REOPENED,
        PERMANENT,
        ALREADY_PERMANENT,
        CONFLICT,
        UNKNOWN
    }

    public static SeckillCancellationResult parse(String raw) {
        if (raw == null || raw.isBlank()) return new SeckillCancellationResult(Status.UNKNOWN, null);
        String[] parts = raw.split("\\|", 2);
        try {
            return switch (parts[0]) {
                case "REOPENED" -> new SeckillCancellationResult(
                        Status.REOPENED, Integer.valueOf(parts[1]));
                case "ALREADY_REOPENED" -> new SeckillCancellationResult(
                        Status.ALREADY_REOPENED, Integer.valueOf(parts[1]));
                case "PERMANENT" -> new SeckillCancellationResult(Status.PERMANENT, null);
                case "ALREADY_PERMANENT" -> new SeckillCancellationResult(
                        Status.ALREADY_PERMANENT, null);
                case "CONFLICT" -> new SeckillCancellationResult(Status.CONFLICT, null);
                default -> new SeckillCancellationResult(Status.UNKNOWN, null);
            };
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
            return new SeckillCancellationResult(Status.UNKNOWN, null);
        }
    }
}
