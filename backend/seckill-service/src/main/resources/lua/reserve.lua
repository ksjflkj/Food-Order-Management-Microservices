if redis.call('HGET', KEYS[4], 'status') ~= 'RUNNING' then
    return 'NOT_RUNNING'
end
-- 结束时间栅栏：读 endTimeMillis（epoch 毫秒）与 Redis 服务端 TIME 数值比较。
--
-- 原实现把调用方的 LocalDateTime.now() 作为 ARGV 传进来，与 hash 里的 endTime 比字符串。
-- 病根是时钟来源而不是比较方式：now 取自各应用节点自己的墙上时钟，时钟快的节点提前关闸、
-- 慢的节点在活动结束后继续放行，同一活动在不同节点上可以给出不同判定；而且 reserve 用裸
-- now()、预热侧用可注入的 Clock（生产为 Asia/Shanghai），两条路径连时区都不保证一致。
-- 改读 Redis 单点时钟后所有节点看到同一个 now，判定不再依赖调用方——now 已不再作为参数传入。
--
-- （字典序比较本身对 LocalDateTime.toString() 是成立的：秒以上定宽、小数秒补齐到 3/6/9 位，
--   字符串序与时序一致。所以这里换成数值比较是为了配合服务端时钟，不是在修字典序。）
--
-- 字段缺失（预热于本改动之前的旧 hash）按"已结束"拒绝：栅栏宁可误拒也不能静默失效。
-- inspect-activity.lua 已把该字段计入快照完整性，缺失会被巡检判为不完整并重新预热补上，
-- 误拒窗口以一个扫描周期为界。
local endTimeMillis = tonumber(redis.call('HGET', KEYS[4], 'endTimeMillis'))
if not endTimeMillis then
    return 'NOT_RUNNING'
end
local serverTime = redis.call('TIME')
local nowMillis = tonumber(serverTime[1]) * 1000 + math.floor(tonumber(serverTime[2]) / 1000)
if nowMillis >= endTimeMillis then
    return 'NOT_RUNNING'
end
if redis.call('EXISTS', KEYS[1]) == 0 then
    return 'NOT_WARMED'
end
if redis.call('HEXISTS', KEYS[8], ARGV[1]) == 1 then
    return 'RETRY_LIMIT'
end
local cancellationCount = tonumber(redis.call('HGET', KEYS[6], ARGV[1]) or '0')
local maxCancellationRebuys = tonumber(ARGV[7])
if not maxCancellationRebuys or cancellationCount > maxCancellationRebuys then
    return 'RETRY_LIMIT'
end
local cooldownTtl = redis.call('PTTL', KEYS[7])
if cooldownTtl > 0 then
    return 'COOLDOWN|' .. tostring(cooldownTtl)
end
local existing = redis.call('HGET', KEYS[2], ARGV[1])
if existing then
    return 'ALREADY|' .. existing
end
local stock = tonumber(redis.call('GET', KEYS[1]))
local quantity = tonumber(ARGV[3])
if stock < quantity then
    return 'OUT_OF_STOCK'
end
redis.call('DECRBY', KEYS[1], quantity)
redis.call('HSET', KEYS[2], ARGV[1], ARGV[2])
local buyersTtl = tonumber(ARGV[4])
local metricsTtl = redis.call('PTTL', KEYS[5])
if metricsTtl > buyersTtl then
    buyersTtl = metricsTtl
end
redis.call('PEXPIRE', KEYS[2], buyersTtl)
redis.call('HINCRBY', KEYS[5], 'reservationCount', 1)
redis.call('HSET', KEYS[3],
        'status', 'QUEUING',
        'userId', ARGV[1],
        'activityId', ARGV[5],
        'quantity', ARGV[3],
        'message', '排队中')
redis.call('PEXPIRE', KEYS[3], ARGV[6])
return 'OK|' .. tostring(stock - quantity)
