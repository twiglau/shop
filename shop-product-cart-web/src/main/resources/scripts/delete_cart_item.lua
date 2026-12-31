-- 删除购物项（原子）：同时删除 hash field 与 sorted 中的 skuId，并刷新双 key TTL
-- KEYS[1] 购物车 hash, KEYS[2] 购物车 sorted
-- ARGV[1] skuId, ARGV[2] TTL（秒）
local removed = redis.call('HDEL', KEYS[1], ARGV[1])
redis.call('LREM', KEYS[2], 0, ARGV[1])
redis.call('EXPIRE', KEYS[1], ARGV[2])
redis.call('EXPIRE', KEYS[2], ARGV[2])
return removed
