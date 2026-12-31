package org.twiglau.shop.productcartweb.service.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.twiglau.shop.common.feign.SKUClient;
import org.twiglau.shop.common.pojo.SkuInfo;
import org.twiglau.shop.common.service.IProductCartService;
import org.twiglau.shop.common.utils.RedisUtils;
import org.twiglau.shop.common.vo.Cart;
import org.twiglau.shop.common.vo.CartItem;
import org.twiglau.shop.common.vo.UserInfo;
import org.twiglau.shop.productcartweb.exception.CartServiceUnavailableException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 购物车服务实现：未登录用 cart:{userKey}，登录后用 cart:{userId}，
 * 首次访问登录车时把临时车合并进来（同 SKU 数量叠加、顺序重排、删除临时车）。
 */
@Service
public class ProductCartServiceImpl implements IProductCartService {

    private static final Logger log = LoggerFactory.getLogger(ProductCartServiceImpl.class);

    private static final String CART_PREFIX = "cart:";
    private static final String SORTED_SUFFIX = ":sorted";
    /** 与 user-key cookie 的 30 天有效期对齐，每次写购物车后滑动刷新 */
    private static final int CART_TTL_SECONDS = 30 * 24 * 60 * 60;
    /** 单个商品最大购买数量，数量控件与后端共用 */
    private static final int MAX_CART_ITEM_NUMBER = 99;

    /**
     * 严格原子的临时车合并脚本：Redis 单线程执行「读临时车 sorted + 逐项合并 + 写登录车 + 删临时车」，
     * 天然原子且幂等，无需分布式锁。脚本正文见 resources/scripts/merge_cart.lua：
     * KEYS[1]=临时车 hash, KEYS[2]=临时车 sorted, KEYS[3]=登录车 hash, KEYS[4]=登录车 sorted；
     * ARGV[1]=购物车 TTL（秒）。
     * <p>精度说明：Java 侧把 BigDecimal 序列化为字符串，Lua cjson 原样透传，避免 double 精度损失；
     * 新商品直接透传原始 JSON，不经过 cjson.encode。</p>
     */
    private static final DefaultRedisScript<Long> MERGE_CART_SCRIPT = new DefaultRedisScript<>();

    static {
        // 指定 classpath 路径即可，首次执行时读取并缓存脚本 SHA1
        MERGE_CART_SCRIPT.setLocation(new ClassPathResource("scripts/merge_cart.lua"));
        MERGE_CART_SCRIPT.setResultType(Long.class);
    }

    private final SKUClient skuClient;
    private final RedisUtils redisUtils;
    private final StringRedisTemplate stringRedisTemplate;
    /** BigDecimal 以字符串写入 Redis，避免 Lua cjson 的 double 精度损失与标度变化 */
    private final Gson gson = new GsonBuilder()
            .registerTypeAdapter(BigDecimal.class, (JsonSerializer<BigDecimal>) (src, typeOfSrc, context) ->
                    new JsonPrimitive(src.toPlainString()))
            .create();

    public ProductCartServiceImpl(SKUClient skuClient, RedisUtils redisUtils,
                                  StringRedisTemplate stringRedisTemplate) {
        this.skuClient = skuClient;
        this.redisUtils = redisUtils;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * Redis 探活：RedisUtils 内部吞掉异常并返回 false/null，无法区分「无数据」与「服务不可用」。
     * 这里直接用 StringRedisTemplate 发一次轻量命令，让连接失败/超时显式抛出，触发熔断与友好提示。
     */
    private void assertRedisAvailable() {
        try {
            stringRedisTemplate.hasKey("cart:health");
        } catch (Exception e) {
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试", e);
        }
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public CartItem addToCart(UserInfo userInfo, Long skuId, Integer num) {
        assertRedisAvailable();
        if (skuId == null) {
            throw new IllegalArgumentException("skuId 不能为空");
        }
        int addNum = num == null || num <= 0 ? 1 : num;
        String cartKey = cartKey(userInfo);
        String field = skuId.toString();

        Object cached = redisUtils.hget(cartKey, field);
        CartItem cartItem;
        if (cached == null) {
            SkuInfo skuInfo = skuClient.findBySkuInfoId(skuId.intValue());
            if (skuInfo == null) {
                throw new IllegalArgumentException("商品不存在，skuId=" + skuId);
            }
            cartItem = new CartItem();
            BeanUtils.copyProperties(skuInfo, cartItem);
            cartItem.setSkuId(skuId);
            cartItem.setPrice(skuInfo.getPrice() == null ? BigDecimal.ZERO : BigDecimal.valueOf(skuInfo.getPrice()));
            cartItem.setNumber(addNum);
            cartItem.setCheck(true);
        } else {
            cartItem = gson.fromJson(cached.toString(), CartItem.class);
            cartItem.setNumber(cartItem.getNumber() + addNum);
            // 再次加入同一 SKU 时移到最前，避免 sorted 列表出现重复 skuId
            redisUtils.lrem(sortedKey(cartKey), field);
        }

        if (!redisUtils.hset(cartKey, field, gson.toJson(cartItem))
                || !redisUtils.lpush(sortedKey(cartKey), field)) {
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试");
        }
        refreshCartTtl(cartKey);
        return cartItem;
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public Cart getUserCart(UserInfo userInfo) {
        return doGetUserCart(userInfo);
    }

    private Cart doGetUserCart(UserInfo userInfo) {
        assertRedisAvailable();
        String cartKey = cartKey(userInfo);

        // 登录用户：先把临时车合并到登录车（幂等，合并完立即删除临时车）
        if (StringUtils.hasText(userInfo.getUserId())) {
            mergeTempCart(userInfo);
        }

        Cart cart = new Cart();
        cart.setCartItems(getCartItemsByUser(cartKey));
        return cart;
    }

    /**
     * 合并临时购物车到登录购物车：单次 Lua 脚本在 Redis 内原子完成，并发请求不会重复叠加。
     * 1. 临时车按加入顺序（sorted 逆序）逐项合并，同 SKU 数量叠加、勾选状态取并集；
     * 2. 同步 sorted 顺序，使临时车商品排在登录车商品之前；
     * 3. 删除临时车 hash 与 sorted，并刷新登录车 TTL。
     */
    private void mergeTempCart(UserInfo userInfo) {
        // 订单模块通过 Feign 传 UserInfo 时可能只有 userId，没有 userKey
        if (!StringUtils.hasText(userInfo.getUserKey())) {
            return;
        }
        String tempKey = CART_PREFIX + userInfo.getUserKey();
        String userCartKey = CART_PREFIX + userInfo.getUserId();
        List<String> keys = Arrays.asList(
                tempKey, sortedKey(tempKey), userCartKey, sortedKey(userCartKey));
        try {
            // StringRedisTemplate 的 key/value 均为 StringRedisSerializer，ARGV 必须传 String
            stringRedisTemplate.execute(MERGE_CART_SCRIPT, keys, String.valueOf(CART_TTL_SECONDS));
        } catch (Exception e) {
            // 脚本执行异常直接抛出并转成业务异常，交给熔断与 CartDegradationHandler 处理
            log.warn("合并临时车 Lua 脚本执行失败, keys={}", keys, e);
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试", e);
        }
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public void checkCartItem(UserInfo userInfo, Long skuId, Integer check) {
        assertRedisAvailable();
        CartItem cartItem = getCartItemBySkuId(cartKey(userInfo), skuId);
        if (cartItem == null) {
            return;
        }
        cartItem.setCheck(check != null && check == 1);
        String cartKey = cartKey(userInfo);
        if (!redisUtils.hset(cartKey, skuId.toString(), gson.toJson(cartItem))) {
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试");
        }
        refreshCartTtl(cartKey);
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public void changeCartItemNumber(UserInfo userInfo, Long skuId, Integer number) {
        assertRedisAvailable();
        String cartKey = cartKey(userInfo);
        if (number == null || number < 1) {
            // 数量最小为 1：不允许通过改数量接口隐式删除商品，删除只走 deleteCartItemBySkuId
            return;
        }
        int targetNumber = Math.min(number, MAX_CART_ITEM_NUMBER);
        CartItem cartItem = getCartItemBySkuId(cartKey, skuId);
        if (cartItem == null) {
            return;
        }
        cartItem.setNumber(targetNumber);
        if (!redisUtils.hset(cartKey, skuId.toString(), gson.toJson(cartItem))) {
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试");
        }
        refreshCartTtl(cartKey);
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public void deleteCartItemBySkuId(UserInfo userInfo, Long skuId) {
        doDeleteCartItemBySkuId(userInfo, skuId);
    }

    private void doDeleteCartItemBySkuId(UserInfo userInfo, Long skuId) {
        assertRedisAvailable();
        String cartKey = cartKey(userInfo);
        redisUtils.hdel(cartKey, skuId.toString());
        redisUtils.lrem(sortedKey(cartKey), skuId.toString());
        refreshCartTtl(cartKey);
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public List<CartItem> getCheckedCartItems(UserInfo userInfo) {
        List<CartItem> cartItems = doGetUserCart(userInfo).getCartItems();
        if (CollectionUtils.isEmpty(cartItems)) {
            return Collections.emptyList();
        }
        return cartItems.stream()
                .filter(item -> Boolean.TRUE.equals(item.getCheck()))
                .peek(item -> {
                    // 结算前不限用 Redis 里的旧价，按商品服务实时价刷新
                    BigDecimal currentPrice = skuClient.findPriceBySkuId(item.getSkuId());
                    if (currentPrice != null) {
                        item.setPrice(currentPrice);
                    }
                })
                .collect(Collectors.toList());
    }

    private String cartKey(UserInfo userInfo) {
        return StringUtils.hasText(userInfo.getUserId())
                ? CART_PREFIX + userInfo.getUserId()
                : CART_PREFIX + userInfo.getUserKey();
    }

    private String sortedKey(String cartKey) {
        return cartKey + SORTED_SUFFIX;
    }

    /** 每次写购物车后刷新两个 key 的 TTL，实现滑动过期 */
    private void refreshCartTtl(String cartKey) {
        redisUtils.expire(cartKey, CART_TTL_SECONDS);
        redisUtils.expire(sortedKey(cartKey), CART_TTL_SECONDS);
    }

    private CartItem getCartItemBySkuId(String cartKey, Long skuId) {
        if (skuId == null) {
            return null;
        }
        Object json = redisUtils.hget(cartKey, skuId.toString());
        return json == null ? null : gson.fromJson(json.toString(), CartItem.class);
    }

    private List<CartItem> getCartItemsByUser(String cartKey) {
        List<String> sortedSkuIds = redisUtils.listAll(sortedKey(cartKey));
        if (CollectionUtils.isEmpty(sortedSkuIds)) {
            return new ArrayList<>();
        }
        List<CartItem> items = new ArrayList<>();
        for (String skuId : sortedSkuIds) {
            Object json = redisUtils.hget(cartKey, skuId);
            if (json == null) {
                continue;
            }
            CartItem item = gson.fromJson(json.toString(), CartItem.class);
            if (item != null) {
                items.add(item);
            }
        }
        return items;
    }

}
