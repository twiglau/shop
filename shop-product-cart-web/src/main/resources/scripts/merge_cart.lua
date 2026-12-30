-- 临时购物车合并到登录购物车（原子执行，天然幂等）
-- KEYS[1] 临时车 hash, KEYS[2] 临时车 sorted
-- KEYS[3] 登录车 hash, KEYS[4] 登录车 sorted
-- ARGV[1] 购物车 TTL（秒）
--
-- 精度说明：Java 侧 Gson 把 BigDecimal 序列化为字符串，cjson 解码后 price 仍是 Lua string，
-- 编码时原样输出，不会经过 double；新商品直接透传原始 JSON，不经过 cjson.encode。
local tempSorted = redis.call('LRANGE', KEYS[2], 0, -1)
local merged = 0
-- 逆序遍历：sorted 是 LPUSH 维护的，逆序才是用户加入的先后顺序
for i = #tempSorted, 1, -1 do
  local skuId = tempSorted[i]
  local tempRaw = redis.call('HGET', KEYS[1], skuId)
  if tempRaw then
    local userRaw = redis.call('HGET', KEYS[3], skuId)
    if userRaw then
      local tempItem = cjson.decode(tempRaw)
      local userItem = cjson.decode(userRaw)
      userItem.number = (tonumber(userItem.number) or 0) + (tonumber(tempItem.number) or 0)
      userItem.check = (userItem.check == true or tempItem.check == true)
      redis.call('HSET', KEYS[3], skuId, cjson.encode(userItem))
    else
      redis.call('HSET', KEYS[3], skuId, tempRaw)
    end
    redis.call('LREM', KEYS[4], 0, skuId)
    redis.call('LPUSH', KEYS[4], skuId)
    merged = merged + 1
  end
end
redis.call('DEL', KEYS[1], KEYS[2])
redis.call('EXPIRE', KEYS[3], ARGV[1])
redis.call('EXPIRE', KEYS[4], ARGV[1])
return merged
