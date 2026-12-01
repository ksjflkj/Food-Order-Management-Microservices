local marker = redis.call('GET', KEYS[7])
if marker == 'REOPEN' then
    local count = tonumber(redis.call('HGET', KEYS[5], ARGV[1]) or '0')
    return 'ALREADY_REOPENED|' .. tostring(count)
end
if marker == 'PERMANENT' then
    return 'ALREADY_PERMANENT'
end

local stateTtl = tonumber(ARGV[5])
local activityTtl = redis.call('PTTL', KEYS[4])
if activityTtl > stateTtl then stateTtl = activityTtl end

local function extendHashTtl(key, ttl)
    local currentTtl = redis.call('PTTL', key)
    if currentTtl < ttl then redis.call('PEXPIRE', key, ttl) end
end

local function writeResult(mode, message)
    redis.call('HSET', KEYS[3],
            'status', 'CANCELLED',
            'userId', ARGV[1],
            'activityId', ARGV[4],
            'quantity', ARGV[3],
            'message', message,
            'releaseMode', mode)
    extendHashTtl(KEYS[3], stateTtl)
end

local buyer = redis.call('HGET', KEYS[2], ARGV[1])
if buyer and buyer ~= ARGV[2] then return 'CONFLICT' end

-- 与 reserve.lua 同一套栅栏：epoch 毫秒 + Redis 服务端 TIME，不再依赖调用方传入的墙上时间。
-- 字段缺失沿用原实现的判定（原为 `not endTime`）：活动窗口无法确认时按已结束处理，
-- 走永久释放而非归还库存——归还会把一份 DB 不承认的可售量放回热路径。
local running = redis.call('HGET', KEYS[4], 'status') == 'RUNNING'
local endTimeMillis = tonumber(redis.call('HGET', KEYS[4], 'endTimeMillis'))
local expired = true
if endTimeMillis then
    local serverTime = redis.call('TIME')
    local nowMillis = tonumber(serverTime[1]) * 1000 + math.floor(tonumber(serverTime[2]) / 1000)
    expired = nowMillis >= endTimeMillis
end
if not running or expired or redis.call('EXISTS', KEYS[1]) == 0 then
    if buyer == ARGV[2] then redis.call('HDEL', KEYS[2], ARGV[1]) end
    redis.call('HSET', KEYS[8], ARGV[1], 'PERMANENT')
    extendHashTtl(KEYS[8], stateTtl)
    writeResult('PERMANENT', '秒杀订单已取消')
    redis.call('SET', KEYS[7], 'PERMANENT', 'PX', stateTtl)
    return 'PERMANENT'
end
if buyer ~= ARGV[2] then return 'CONFLICT' end

local quantity = tonumber(ARGV[3])
if not quantity or quantity <= 0 then return 'CONFLICT' end
redis.call('INCRBY', KEYS[1], quantity)
redis.call('HDEL', KEYS[2], ARGV[1])
local cancellationCount = redis.call('HINCRBY', KEYS[5], ARGV[1], 1)
extendHashTtl(KEYS[5], stateTtl)
if cancellationCount > tonumber(ARGV[7]) then
    redis.call('HSET', KEYS[8], ARGV[1], 'RETRY_LIMIT')
    extendHashTtl(KEYS[8], stateTtl)
end
redis.call('SET', KEYS[6], '1', 'PX', ARGV[6])
writeResult('REOPEN', '已放弃抢购，库存资格已释放')
redis.call('HSET', KEYS[3],
        'cancellationCount', tostring(cancellationCount),
        'cooldownUntil', ARGV[8])
redis.call('SET', KEYS[7], 'REOPEN', 'PX', stateTtl)
return 'REOPENED|' .. tostring(cancellationCount)
