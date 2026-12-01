package com.foodorder.merchant.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.dto.BusinessHoursDTO;
import com.foodorder.merchant.dto.BusinessRuleSaveDTO;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;

final class BusinessRulePolicy {
    private static final int WEEK_MINUTES = 7 * 24 * 60;

    private BusinessRulePolicy() { }

    static void validate(BusinessRuleSaveDTO rule) {
        if (rule == null || rule.getExpectedVersion() == null || rule.getExpectedVersion() < 0
                || rule.getExpectedVersion() == Long.MAX_VALUE) {
            throw new BusinessException("经营规则版本无效");
        }
        zone(rule.getTimezone());
        if (rule.getModes() == null || rule.getModes().isEmpty() || rule.getModes().size() > 2
                || rule.getModes().stream().anyMatch(mode -> !"DELIVERY".equals(mode) && !"PICKUP".equals(mode))
                || new HashSet<>(rule.getModes()).size() != rule.getModes().size()) {
            throw new BusinessException("履约方式无效");
        }
        var areas = rule.getServiceAreaCodes();
        if (areas == null || areas.size() > 100 || new HashSet<>(areas).size() != areas.size()
                || areas.stream().anyMatch(a -> a == null || !a.matches("[A-Z0-9][A-Z0-9_-]{0,31}"))
                || (rule.getModes().contains("DELIVERY") && areas.isEmpty())) {
            throw new BusinessException("配送区域不能为空、重复或包含无效编码");
        }
        money(rule.getDeliveryMinimum());
        money(rule.getPickupMinimum());
        money(rule.getDeliveryFee());
        weeklyMinutes(rule.getHours());
    }

    static boolean isOpen(BusinessRuleSaveDTO rule, Instant instant) {
        var local = instant.atZone(zone(rule.getTimezone()));
        int minute = (local.getDayOfWeek().getValue() - 1) * 1440 + local.getHour() * 60 + local.getMinute();
        return weeklyMinutes(rule.getHours())[minute];
    }

    private static boolean[] weeklyMinutes(List<BusinessHoursDTO> hours) {
        if (hours == null || hours.isEmpty() || hours.size() > 28) {
            throw new BusinessException("请配置1至28个营业时段");
        }
        boolean[] minutes = new boolean[WEEK_MINUTES];
        for (BusinessHoursDTO period : hours) {
            if (period == null || period.getDayOfWeek() == null || period.getDayOfWeek() < 1 || period.getDayOfWeek() > 7) {
                throw new BusinessException("营业星期无效");
            }
            int start = minute(period.getStart(), false);
            int end = minute(period.getEnd(), true);
            if (start == end) {
                throw new BusinessException("营业开始和结束时间不能相同，全天营业请使用00:00至24:00");
            }
            if (end < start) { end += 1440; }
            int offset = (period.getDayOfWeek() - 1) * 1440;
            for (int current = start; current < end; current++) {
                int index = (offset + current) % WEEK_MINUTES;
                if (minutes[index]) { throw new BusinessException("营业时段重叠，请合并后保存"); }
                minutes[index] = true;
            }
        }
        return minutes;
    }

    private static int minute(String value, boolean end) {
        if (end && "24:00".equals(value)) { return 1440; }
        if (value == null || !value.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")) {
            throw new BusinessException("营业时间格式应为HH:mm");
        }
        return Integer.parseInt(value.substring(0, 2)) * 60 + Integer.parseInt(value.substring(3));
    }

    private static ZoneId zone(String value) {
        try {
            if (value == null || value.length() > 64) { throw new DateTimeException("invalid zone"); }
            return ZoneId.of(value);
        } catch (DateTimeException ex) {
            throw new BusinessException("营业时区无效");
        }
    }

    static void money(BigDecimal value) {
        if (value == null || value.signum() < 0 || value.compareTo(new BigDecimal("99999.99")) > 0
                || value.stripTrailingZeros().scale() > 2) {
            throw new BusinessException("金额必须为0至99999.99元且最多两位小数");
        }
    }
}
