-- 权限索引已撤销后才回收一次配额，保留墓碑拒绝迟到的上传预留。
local receipt = redis.call('GET', KEYS[2])
if receipt == 'RETIRED' then return 0 end
local bytes = tonumber(receipt or '0')
local used = tonumber(redis.call('GET', KEYS[1]) or '0')
redis.call('SET', KEYS[1], math.max(0, used - bytes))
redis.call('SET', KEYS[2], 'RETIRED')
return bytes
