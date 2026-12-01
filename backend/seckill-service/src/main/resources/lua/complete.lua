local quantity = tonumber(ARGV[3])
local resultTtl = tonumber(ARGV[5])
local orderId = tonumber(ARGV[6])
if not quantity or quantity <= 0
        or not resultTtl or resultTtl <= 0
        or not orderId or orderId <= 0
        or not ARGV[7] or ARGV[7] == ''
        or not ARGV[8] or ARGV[8] == '' then
    return 0
end

local metricsExists = redis.call('EXISTS', KEYS[4]) == 1
local terminalField = 'terminal:' .. ARGV[2]
local terminal = nil
if metricsExists then terminal = redis.call('HGET', KEYS[4], terminalField) end

local function restoreReservation(userId, reservedQuantity, ttl)
    local existing = redis.call('HGET', KEYS[2], userId)
    if existing ~= ARGV[2] and redis.call('EXISTS', KEYS[1]) == 1 then
        redis.call('DECRBY', KEYS[1], reservedQuantity)
    end
    redis.call('HSET', KEYS[2], userId, ARGV[2])
    local currentTtl = redis.call('PTTL', KEYS[2])
    if ttl > 0 and (currentTtl < 0 or currentTtl < ttl) then
        redis.call('PEXPIRE', KEYS[2], ttl)
    end
end

local function recordSuccess()
    if not metricsExists or terminal == 'SUCCESS' then return end
    redis.call('HINCRBY', KEYS[4], 'successCount', 1)
    redis.call('HSET', KEYS[4], terminalField, 'SUCCESS')
    terminal = 'SUCCESS'
end

local function conflicts(field, expected)
    local stored = redis.call('HGET', KEYS[3], field)
    return stored and stored ~= expected
end

local function writeSuccess()
    redis.call('HSET', KEYS[3],
            'status', 'SUCCESS',
            'userId', ARGV[1],
            'activityId', ARGV[4],
            'quantity', ARGV[3],
            'message', '秒杀成功，请及时支付',
            'orderId', ARGV[6],
            'orderNo', ARGV[7],
            'expireTime', ARGV[8])
end

local status = redis.call('HGET', KEYS[3], 'status')
if terminal == 'FAILED' then
    redis.call('HSET', KEYS[3],
            'status', 'FAILED',
            'userId', ARGV[1],
            'activityId', ARGV[4],
            'quantity', ARGV[3],
            'message', '秒杀失败')
    redis.call('HDEL', KEYS[3], 'orderId', 'orderNo', 'expireTime')
    if redis.call('PTTL', KEYS[3]) < 0 then
        redis.call('PEXPIRE', KEYS[3], resultTtl)
    end
    return 0
end
if status == 'FAILED' then return 0 end

if not status then
    local buyerSeckillNo = redis.call('HGET', KEYS[2], ARGV[1])
    if terminal ~= 'SUCCESS' then
        if buyerSeckillNo ~= ARGV[2] then return 0 end
        restoreReservation(ARGV[1], quantity, resultTtl)
        recordSuccess()
    elseif buyerSeckillNo == ARGV[2] then
        restoreReservation(ARGV[1], quantity, resultTtl)
    end
    writeSuccess()
    redis.call('PEXPIRE', KEYS[3], resultTtl)
    return 3
end

if conflicts('userId', ARGV[1])
        or conflicts('activityId', ARGV[4])
        or conflicts('quantity', ARGV[3]) then
    return 0
end

if status == 'SUCCESS' then
    if conflicts('orderId', ARGV[6])
            or conflicts('orderNo', ARGV[7])
            or conflicts('expireTime', ARGV[8]) then
        return 0
    end
    writeSuccess()
    if metricsExists and terminal ~= 'SUCCESS' then
        redis.call('HSET', KEYS[4], terminalField, 'SUCCESS')
        terminal = 'SUCCESS'
    end
    return 1
end

if status ~= 'QUEUING' then return 0 end
if redis.call('HGET', KEYS[2], ARGV[1]) ~= ARGV[2] then return 0 end
writeSuccess()
recordSuccess()
return 1
