-- 同一私有存储键只占用一次字节配额，未知落盘结果保留预留供原请求重试。
local attempts = redis.call('INCR', KEYS[1])
if attempts == 1 or redis.call('PTTL', KEYS[1]) < 0 then redis.call('PEXPIRE', KEYS[1], ARGV[2]) end
if attempts > tonumber(ARGV[1]) then return -1 end
local receipt = redis.call('GET', KEYS[3])
if receipt == 'RETIRED' then return -4 end
if receipt then
    if tonumber(receipt) ~= tonumber(ARGV[3]) then return -3 end
    return 1
end
local used = tonumber(redis.call('GET', KEYS[2]) or '0')
if used + tonumber(ARGV[3]) > tonumber(ARGV[4]) then return -2 end
redis.call('INCRBY', KEYS[2], ARGV[3])
redis.call('SET', KEYS[3], ARGV[3])
return 1
