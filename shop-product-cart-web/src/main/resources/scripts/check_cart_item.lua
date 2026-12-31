-- 勾选 / 取消勾选（原子）：只修改目标 CartItem 的 check 字段并刷新双 key TTL
-- KEYS[1] 购物车 hash, KEYS[2] 购物车 sorted
-- ARGV[1] skuId, ARGV[2] "1" 勾选 / "0" 取消, ARGV[3] TTL（秒）
local raw = redis.call('HGET', KEYS[1], ARGV[1])
if not raw then
  return 0
end

local item = cjson.decode(raw)
item.check = (ARGV[2] == '1')
redis.call('HSET', KEYS[1], ARGV[1], cjson.encode(item))
redis.call('EXPIRE', KEYS[1], ARGV[3])
redis.call('EXPIRE', KEYS[2], ARGV[3])
return 1
