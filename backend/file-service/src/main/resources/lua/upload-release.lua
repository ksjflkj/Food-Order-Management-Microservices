local bytes = tonumber(ARGV[1])
local used = tonumber(redis.call('GET', KEYS[1]) or '0')
if bytes <= 0 or used <= 0 then
    return used
end
if used <= bytes then
    redis.call('DEL', KEYS[1])
    return 0
end
return redis.call('DECRBY', KEYS[1], bytes)
