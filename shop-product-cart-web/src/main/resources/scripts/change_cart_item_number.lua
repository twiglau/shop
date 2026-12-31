-- 修改数量（原子）：目标数量限制在 1~max，写回 CartItem 并刷新双 key TTL
-- KEYS[1] 购物车 hash, KEYS[2] 购物车 sorted
-- ARGV[1] skuId, ARGV[2] 目标数量, ARGV[3] TTL（秒）, ARGV[4] 单商品数量上限
local raw = redis.call('HGET', KEYS[1], ARGV[1])
if not raw then
  return 0
end

local item = cjson.decode(raw)
local target = tonumber(ARGV[2]) or 1
local maxNum = tonumber(ARGV[4]) or 99
if target > maxNum then
  target = maxNum
end
if target < 1 then
  target = 1
end

item.number = target
redis.call('HSET', KEYS[1], ARGV[1], cjson.encode(item))
redis.call('EXPIRE', KEYS[1], ARGV[3])
redis.call('EXPIRE', KEYS[2], ARGV[3])
return 1
