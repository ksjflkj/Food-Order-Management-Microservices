-- endTimeMillis 计入快照完整性：reserve/cancel 的结束栅栏依赖它，缺失即拒绝下单。
-- 本改动之前预热的 hash 没有该字段，巡检会把它判为快照不完整并重新预热补齐。
local fields = redis.call('HMGET', KEYS[1],
        'status', 'id', 'dishId', 'merchantId', 'seckillPrice', 'startTime', 'endTime', 'endTimeMillis')
local status = fields[1]
local validStatus = status == 'DRAFT' or status == 'PENDING_REVIEW' or status == 'REJECTED'
        or status == 'APPROVED' or status == 'READY' or status == 'RUNNING'
        or status == 'ENDED' or status == 'CANCELLED' or status == 'TERMINATED'
local activity = 0
if validStatus then
    activity = 1
    for index = 2, 8 do
        if not fields[index] or fields[index] == '' then
            activity = 0
            break
        end
    end
end
local stock = redis.call('EXISTS', KEYS[2])
return tostring(activity) .. '|' .. tostring(stock)
