if ARGV[15] ~= 'SUCCESS' then
    return -2
end
local currentStatus = redis.call('HGET', KEYS[2], 'status')
if currentStatus == 'ENDED' or currentStatus == 'CANCELLED' or currentStatus == 'TERMINATED' then
    return -1
end
local created = 0
if redis.call('EXISTS', KEYS[1]) == 0 then
    redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
    created = 1
end
redis.call('PEXPIRE', KEYS[1], ARGV[2])
redis.call('HSET', KEYS[2],
        'id', ARGV[3],
        'dishId', ARGV[4],
        'merchantId', ARGV[5],
        'seckillPrice', ARGV[6],
        'startTime', ARGV[7],
        'endTime', ARGV[8],
        'endTimeMillis', ARGV[16],
        'status', ARGV[10],
        'merchantName', ARGV[11],
        'dishName', ARGV[12],
        'dishImage', ARGV[13],
        'originalPrice', ARGV[14])
redis.call('PEXPIRE', KEYS[2], ARGV[9])
redis.call('HSETNX', KEYS[3], 'reservationCount', 0)
redis.call('HSETNX', KEYS[3], 'successCount', 0)
redis.call('HSETNX', KEYS[3], 'failedCount', 0)
redis.call('PEXPIRE', KEYS[3], ARGV[9])
return created
