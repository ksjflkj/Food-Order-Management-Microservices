local attempts = redis.call('INCR', KEYS[1])
if attempts == 1 or redis.call('PTTL', KEYS[1]) < 0 then
    redis.call('PEXPIRE', KEYS[1], ARGV[2])
end
if attempts > tonumber(ARGV[1]) then
    return -1
end

local bytes = tonumber(ARGV[3])
local quota = tonumber(ARGV[4])
local used = tonumber(redis.call('GET', KEYS[2]) or '0')
if used + bytes > quota then
    return -2
end
if bytes > 0 then
    redis.call('INCRBY', KEYS[2], bytes)
end
return 1
