package com.foodorder.common.settlement;

import com.foodorder.common.exception.BusinessException;

/** D1 保留原总收入计佣；D2 在报价时冻结商品计佣基数，支持退款先于完成。 */
public record SettlementRule(long waitSeconds, int commissionBps, Long goodsBaseCents) {
    public SettlementRule(long waitSeconds,int commissionBps) { this(waitSeconds,commissionBps,null); }
    public SettlementRule {
        if (waitSeconds < 0 || waitSeconds > 30 * 86400L || commissionBps < 0 || commissionBps > 10000)
            throw new IllegalArgumentException("Invalid settlement rule");
        if (goodsBaseCents!=null && (waitSeconds!=86400 || goodsBaseCents<0 || goodsBaseCents>9999999999L))
            throw new IllegalArgumentException("Invalid goods settlement rule");
    }
    public boolean goodsOnly() { return goodsBaseCents!=null; }
    public SettlementRule withGoodsBase(long base) {
        if (!goodsOnly()) throw new BusinessException(409,"原规则不支持商品计佣");
        return new SettlementRule(waitSeconds,commissionBps,base);
    }
    public String version() { return (goodsOnly()?"D2_":"D1_") + waitSeconds + "_" + commissionBps + (goodsOnly()?"_"+goodsBaseCents:""); }
    public static boolean isD(String version) { return version != null && (version.startsWith("D1_") || version.startsWith("D2_")); }
    public static SettlementRule parse(String version) {
        try {
            String[] parts = version.split("_", -1);
            var rule = "D2".equals(parts[0]) && parts.length==4
                    ? new SettlementRule(Long.parseLong(parts[1]),Integer.parseInt(parts[2]),Long.parseLong(parts[3]))
                    : new SettlementRule(Long.parseLong(parts[1]), Integer.parseInt(parts[2]));
            if (!rule.version().equals(version)) throw new IllegalArgumentException();
            return rule;
        } catch (RuntimeException ex) { throw new BusinessException(409, "结算规则版本无效"); }
    }
    public long commission(long grossCents) {
        if (grossCents < 0 || grossCents > 19999999998L) throw new BusinessException(409,"收入金额无效");
        long base=goodsOnly()?goodsBaseCents:grossCents;
        if (base>grossCents) throw new BusinessException(409,"商品计佣基数超过原收入");
        return Math.multiplyExact(base,commissionBps) / 10000;
    }
    /** Cumulative floor allocates every commission cent exactly once, including a final full refund. */
    public long netAdjustment(long gross, long previousGrossRefund, long refund) {
        if (goodsOnly()) throw new BusinessException(409,"商品计佣退款缺少分项基数");
        if (gross < 0 || previousGrossRefund < 0 || refund < 0 || Math.addExact(previousGrossRefund,refund) > gross)
            throw new BusinessException(409,"累计调整超过原收入");
        if (gross == 0) return 0;
        long commission = commission(gross);
        var base=java.math.BigInteger.valueOf(gross);
        var fee=java.math.BigInteger.valueOf(commission);
        return refund - (fee.multiply(java.math.BigInteger.valueOf(previousGrossRefund+refund)).divide(base).longValueExact()
                - fee.multiply(java.math.BigInteger.valueOf(previousGrossRefund)).divide(base).longValueExact());
    }
    public long goodsNetAdjustment(long gross,long previousGoodsRefund,long goodsRefund,long refund) {
        if (!goodsOnly() || previousGoodsRefund<0 || goodsRefund<0 || refund<goodsRefund
                || Math.addExact(previousGoodsRefund,goodsRefund)>goodsBaseCents)
            throw new BusinessException(409,"商品退佣基数无效");
        if (goodsBaseCents==0) return refund;
        var base=java.math.BigInteger.valueOf(goodsBaseCents);var fee=java.math.BigInteger.valueOf(commission(gross));
        long reversal=fee.multiply(java.math.BigInteger.valueOf(previousGoodsRefund+goodsRefund)).divide(base).longValueExact()
                - fee.multiply(java.math.BigInteger.valueOf(previousGoodsRefund)).divide(base).longValueExact();
        return refund-reversal;
    }
}
