if redis.call('EXISTS', KEYS[1]) == 0 then
    return 'MISSING'
end
local current = redis.call('HGET', KEYS[1], 'status')
if current == ARGV[2] then
    return 'ALREADY'
end
if current ~= ARGV[1] then
    return 'CONFLICT'
end
redis.call('HSET', KEYS[1], 'status', ARGV[2])
return 'OK'
