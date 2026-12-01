-- 未决预留对账收敛（docs/2026-08-16-全面代码审查报告.md 秒杀-中1 的自愈通道）。
--
-- 背景：result hash TTL 小于主链 + DLQ 的 MQ 计划退避窗口时，
-- result 过期后 compensate.lua 因拿不到 status 且无 terminal 标记而永远返回 -1（UNRESOLVED），
-- DLQ 重试耗尽被丢弃后，该预留永远无法到达终态：metrics.reservationCount 永远比
-- accepted + failedCount 多，未售释放的前置校验永远等待，商品库存被永久占用。
--
-- 本脚本仅在活动结束超过 pending-reconcile-delay（默认 12h，覆盖保守留存预算）后由
-- SeckillActivityStockReleaseService 触发：把差额记入 failedCount 使账目收敛，
-- 并把这些预留占用的可售单位归还 Redis 库存——这些预留从未落库成订单（accepted 不含它们），
-- DB 侧从未扣减，归还是安全的；之后未售释放会把库存还给商家而不是永久吞掉。
--
-- 现网唯一调用方 SeckillService 每单固定 quantity=1（每人限购一件），预留数即可售单位数。
-- 若将来放开限购数量，此处需改为按单位对账（见 SeckillStockService.reconcilePendingReservations）。
--
-- CAS：reservationCount/failedCount 必须与调用方读取时一致，避免与迟到的补偿/完成交错；
-- 不一致时返回 -1 放弃，等下一轮扫描重算（放弃是安全的：最坏只是继续等待）。
local metricsKey = KEYS[1]
if redis.call('EXISTS', metricsKey) == 0 then return -1 end
local reservationCount = tonumber(redis.call('HGET', metricsKey, 'reservationCount') or '0')
local failedCount = tonumber(redis.call('HGET', metricsKey, 'failedCount') or '0')
if reservationCount ~= tonumber(ARGV[1]) or failedCount ~= tonumber(ARGV[2]) then
    return -1
end
local pending = tonumber(ARGV[3])
if pending <= 0 then return 0 end
redis.call('HINCRBY', metricsKey, 'failedCount', pending)
-- ARGV[4]='1' 归还被卡死预留占用的可售单位；库存 key 已消失时只收敛计数
-- （消失场景由释放路径的 RETRYABLE_STATE_MISSING 兜底，不会走到这里之后的放行）。
if ARGV[4] == '1' and redis.call('EXISTS', KEYS[2]) == 1 then
    redis.call('INCRBY', KEYS[2], pending)
end
return 1
