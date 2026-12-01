-- 写的是与 warmup.lua 同形的快照，endTimeMillis 一并落上：
-- 少了它 inspect-activity.lua 会把这里自己写出的快照判为不完整。
if redis.call('EXISTS', KEYS[1]) == 0 then
    redis.call('HSET', KEYS[1],
        'id', ARGV[1], 'dishId', ARGV[2], 'merchantId', ARGV[3],
        'seckillPrice', ARGV[4], 'startTime', ARGV[5], 'endTime', ARGV[6],
        'endTimeMillis', ARGV[8],
        'status', 'TERMINATED')
    redis.call('PEXPIRE', KEYS[1], ARGV[7])
    return 'OK'
end
redis.call('HSET', KEYS[1], 'status', 'TERMINATED')
return 'ALREADY'
