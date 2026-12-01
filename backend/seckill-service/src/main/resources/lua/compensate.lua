local metricsExists = redis.call('EXISTS', KEYS[4]) == 1
local terminalField = 'terminal:' .. ARGV[2]
local terminal = nil
if metricsExists then terminal = redis.call('HGET', KEYS[4], terminalField) end

local status = redis.call('HGET', KEYS[3], 'status')
if terminal == 'SUCCESS' then return 2 end
if terminal == 'FAILED' then
    if status then
        redis.call('HSET', KEYS[3], 'status', 'FAILED', 'message', ARGV[4])
        redis.call('HDEL', KEYS[3], 'orderId', 'orderNo', 'expireTime')
    end
    return 0
end
if not status then return -1 end
if status == 'FAILED' then
    if metricsExists then
        redis.call('HINCRBY', KEYS[4], 'failedCount', 1)
        redis.call('HSET', KEYS[4], terminalField, 'FAILED')
    end
    return 0
end
if status == 'SUCCESS' then
    if metricsExists then
        redis.call('HSET', KEYS[4], terminalField, 'SUCCESS')
    end
    return 2
end
if status ~= 'QUEUING' then return -1 end
local storedUserId = redis.call('HGET', KEYS[3], 'userId')
local storedQuantity = redis.call('HGET', KEYS[3], 'quantity')
if storedUserId ~= ARGV[1] or storedQuantity ~= ARGV[3] then return -1 end
-- ARGV[5]='1' 归还预扣库存，'0' 不归还。
-- DB 兜底扣减失败（库存不足/栅栏已关）时必须传 '0'：DB 压根没扣成功，
-- 归还会让 Redis 比 DB available_stock 多出一份永不存在的可售量，
-- 后续买家一路放行到 DB 再失败、每次失败又归还一份，漂移自我放大。
if ARGV[5] == '1' and redis.call('EXISTS', KEYS[1]) == 1 then
    redis.call('INCRBY', KEYS[1], ARGV[3])
end
local existing = redis.call('HGET', KEYS[2], ARGV[1])
if existing == ARGV[2] then redis.call('HDEL', KEYS[2], ARGV[1]) end
redis.call('HSET', KEYS[3], 'status', 'FAILED', 'message', ARGV[4])
redis.call('HDEL', KEYS[3], 'orderId', 'orderNo', 'expireTime')
if metricsExists then
    redis.call('HINCRBY', KEYS[4], 'failedCount', 1)
    redis.call('HSET', KEYS[4], terminalField, 'FAILED')
end
return 1
