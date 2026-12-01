local target = ARGV[1]
local allowTerminalOverride = ARGV[2] == '1'
if redis.call('EXISTS', KEYS[1]) == 0 then
    redis.call('HSET', KEYS[1], 'status', target)
    return 'OK'
end
local current = redis.call('HGET', KEYS[1], 'status')
if current == target then
    return 'ALREADY'
end
local currentTerminal = current == 'ENDED' or current == 'CANCELLED' or current == 'TERMINATED'
local targetTerminal = target == 'ENDED' or target == 'CANCELLED' or target == 'TERMINATED'
if not allowTerminalOverride and current == 'TERMINATED' then
    return 'CONFLICT'
end
if not allowTerminalOverride and currentTerminal and not targetTerminal then
    return 'CONFLICT'
end
redis.call('HSET', KEYS[1], 'status', target)
return 'OK'