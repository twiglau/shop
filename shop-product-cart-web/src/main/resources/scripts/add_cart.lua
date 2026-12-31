-- 加购（原子）：同 SKU 累加数量并封顶，一次脚本内同步 hash、sorted 与双 key TTL
-- KEYS[1] 购物车 hash, KEYS[2] 购物车 sorted
-- ARGV[1] skuId
-- ARGV[2] 本次加购数量
-- ARGV[3] 新商品 CartItem JSON（skuId 不存在时写入）
-- ARGV[4] TTL（秒）
-- ARGV[5] 单商品数量上限
local skuId = ARGV[1]
local addNum = tonumber(ARGV[2]) or 1
local ttl = ARGV[4]
local maxNum = tonumber(ARGV[5]) or 99

local raw = redis.call('HGET', KEYS[1], skuId)
local resultJson
if raw then
  local item = cjson.decode(raw)
  local current = tonumber(item.number) or 0
  local nextNumber = current + addNum
  if nextNumber > maxNum then
    nextNumber = maxNum
  end
  item.number = nextNumber
  resultJson = cjson.encode(item)
else
  resultJson = ARGV[3]
end

redis.call('HSET', KEYS[1], skuId, resultJson)
redis.call('LREM', KEYS[2], 0, skuId)
redis.call('LPUSH', KEYS[2], skuId)
redis.call('EXPIRE', KEYS[1], ttl)
redis.call('EXPIRE', KEYS[2], ttl)
return resultJson
