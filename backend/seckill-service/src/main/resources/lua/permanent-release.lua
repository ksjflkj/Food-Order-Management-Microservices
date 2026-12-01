local marker = redis.call('GET', KEYS[5])
if marker == 'PERMANENT' then return 0 end

local stateTtl = tonumber(ARGV[5])
local buyersTtl = redis.call('PTTL', KEYS[1])
if buyersTtl > stateTtl then stateTtl = buyersTtl end

local buyer = redis.call('HGET', KEYS[1], ARGV[1])
if buyer and buyer ~= ARGV[2] then return -1 end
if buyer == ARGV[2] then redis.call('HDEL', KEYS[1], ARGV[1]) end

local function extendHashTtl(key, ttl)
    local currentTtl = redis.call('PTTL', key)
    if currentTtl < ttl then redis.call('PEXPIRE', key, ttl) end
end

redis.call('HSET', KEYS[4], ARGV[1], 'PERMANENT')
extendHashTtl(KEYS[4], stateTtl)
redis.call('DEL', KEYS[3])
redis.call('HSET', KEYS[2],
        'status', 'CANCELLED',
        'userId', ARGV[1],
        'activityId', ARGV[4],
        'quantity', ARGV[3],
        'message', '秒杀订单已取消',
        'releaseMode', 'PERMANENT')
extendHashTtl(KEYS[2], stateTtl)
redis.call('SET', KEYS[5], 'PERMANENT', 'PX', stateTtl)
return 1
