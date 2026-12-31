-- 临时购物车合并到登录购物车（原子执行，天然幂等）
-- KEYS[1] 临时车 hash, KEYS[2] 临时车 sorted
-- KEYS[3] 登录车 hash, KEYS[4] 登录车 sorted
-- ARGV[1] 购物车 TTL（秒）, ARGV[2] 单商品数量上限（如 99）
--
-- 精度说明：Java 侧 Gson 把 BigDecimal 序列化为字符串，cjson 解码后 price 仍是 Lua string，
-- 编码时原样输出，不会经过 double；新商品直接透传原始 JSON，不经过 cjson.encode。
-- local: 声明局部变量，只在该脚本块内有效；不加 local 会写入 Lua 全局环境 _G,多次执行可能互相污染，
-- Redis 脚本里原则上都应该加，除了确需共享的临时标记。
local tempSorted = redis.call('LRANGE', KEYS[2], 0, -1)
local merged = 0
-- 逆序遍历：sorted 是 LPUSH 维护的「新 -> 旧」，逆序才是用户加入的先后顺序
-- for i = 起始，结束，步长 do ... end: 数值 for 循环；这里是倒序(从最后一个下标到1， 步长是 -1)
for i = #tempSorted, 1, -1 do
  local skuId = tempSorted[i]
  local tempRaw = redis.call('HGET', KEYS[1], skuId)
  if tempRaw then
    local userRaw = redis.call('HGET', KEYS[3], skuId)
    if userRaw then
      local tempItem = cjson.decode(tempRaw)
      local userItem = cjson.decode(userRaw)
      local mergedNumber = (tonumber(userItem.number) or 0) + (tonumber(tempItem.number) or 0)
      local maxNumber = tonumber(ARGV[2]) or 99
      if mergedNumber > maxNumber then
        mergedNumber = maxNumber
      end
      userItem.number = mergedNumber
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
