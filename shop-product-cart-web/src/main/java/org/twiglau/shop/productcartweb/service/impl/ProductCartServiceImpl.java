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
 * <p>所有写操作均通过 Lua 脚本在 Redis 内原子完成，避免并发读改写导致数量丢失或 Hash/List 不一致。</p>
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
     * ARGV[1]=购物车 TTL（秒），ARGV[2]=单商品数量上限。
     */
    private static final DefaultRedisScript<Long> MERGE_CART_SCRIPT =
            loadScript("scripts/merge_cart.lua", Long.class);

    /**
     * 加购原子脚本：见 resources/scripts/add_cart.lua。
     * KEYS[1]=购物车 hash, KEYS[2]=购物车 sorted；
     * ARGV[1]=skuId, ARGV[2]=加购数量, ARGV[3]=新商品 JSON, ARGV[4]=TTL, ARGV[5]=数量上限。
     */
    private static final DefaultRedisScript<String> ADD_CART_SCRIPT =
            loadScript("scripts/add_cart.lua", String.class);

    /** 勾选/取消勾选原子脚本：见 resources/scripts/check_cart_item.lua */
    private static final DefaultRedisScript<Long> CHECK_CART_SCRIPT =
            loadScript("scripts/check_cart_item.lua", Long.class);

    /** 修改数量原子脚本：见 resources/scripts/change_cart_item_number.lua */
    private static final DefaultRedisScript<Long> CHANGE_NUMBER_SCRIPT =
            loadScript("scripts/change_cart_item_number.lua", Long.class);

    /** 删除购物项原子脚本：见 resources/scripts/delete_cart_item.lua */
    private static final DefaultRedisScript<Long> DELETE_CART_SCRIPT =
            loadScript("scripts/delete_cart_item.lua", Long.class);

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

    private static <T> DefaultRedisScript<T> loadScript(String location, Class<T> resultType) {
        DefaultRedisScript<T> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(location));
        script.setResultType(resultType);
        return script;
    }

    /**
     * 统一执行 Lua 脚本：失败直接抛业务异常，交给熔断与 CartDegradationHandler 处理，不再静默吞掉。
     */
    private <T> T executeScript(DefaultRedisScript<T> script, List<String> keys, String... args) {
        try {
            return stringRedisTemplate.execute(script, keys, (Object[]) args);
        } catch (Exception e) {
            log.warn("购物车 Lua 脚本执行失败, keys={}", keys, e);
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试", e);
        }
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

    private void validateUserInfo(UserInfo userInfo) {
        if (userInfo == null
                || (!StringUtils.hasText(userInfo.getUserId()) && !StringUtils.hasText(userInfo.getUserKey()))) {
            throw new IllegalArgumentException("购物车用户身份不能为空");
        }
    }

    private void validateSkuId(Long skuId) {
        if (skuId == null || skuId <= 0 || skuId > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("skuId 不合法");
        }
    }

    private int resolveAddNumber(Integer num) {
        if (num == null) {
            return 1;
        }
        if (num < 1 || num > MAX_CART_ITEM_NUMBER) {
            throw new IllegalArgumentException("加购数量必须在 1~" + MAX_CART_ITEM_NUMBER + " 之间");
        }
        return num;
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public CartItem addToCart(UserInfo userInfo, Long skuId, Integer num) {
        validateUserInfo(userInfo);
        validateSkuId(skuId);
        int addNum = resolveAddNumber(num);
        assertRedisAvailable();

        String cartKey = cartKey(userInfo);
        String field = skuId.toString();

        // 加购前校验商品存在并构建最新快照；已有购物项由 Lua 脚本在原值上累加数量
        SkuInfo skuInfo;
        try {
            skuInfo = skuClient.findBySkuInfoId(skuId.intValue());
        } catch (Exception e) {
            log.warn("加购查询商品失败, skuId={}", skuId, e);
            throw new CartServiceUnavailableException("商品服务暂时不可用，请稍后重试", e);
        }
        if (skuInfo == null) {
            throw new IllegalArgumentException("商品不存在，skuId=" + skuId);
        }
        CartItem newItem = new CartItem();
        BeanUtils.copyProperties(skuInfo, newItem);
        newItem.setSkuId(skuId);
        newItem.setPrice(skuInfo.getPrice() == null ? BigDecimal.ZERO : BigDecimal.valueOf(skuInfo.getPrice()));
        newItem.setNumber(addNum);
        newItem.setCheck(true);

        List<String> keys = Arrays.asList(cartKey, sortedKey(cartKey));
        String updatedJson = executeScript(ADD_CART_SCRIPT, keys,
                field, String.valueOf(addNum), gson.toJson(newItem),
                String.valueOf(CART_TTL_SECONDS), String.valueOf(MAX_CART_ITEM_NUMBER));
        if (!StringUtils.hasText(updatedJson)) {
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试");
        }
        return gson.fromJson(updatedJson, CartItem.class);
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public Cart getUserCart(UserInfo userInfo) {
        return doGetUserCart(userInfo);
    }

    private Cart doGetUserCart(UserInfo userInfo) {
        validateUserInfo(userInfo);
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
     * 1. 临时车按加入顺序（sorted 逆序）逐项合并，同 SKU 数量叠加并封顶、勾选状态取并集；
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
        executeScript(MERGE_CART_SCRIPT, keys,
                String.valueOf(CART_TTL_SECONDS), String.valueOf(MAX_CART_ITEM_NUMBER));
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public void checkCartItem(UserInfo userInfo, Long skuId, Integer check) {
        validateUserInfo(userInfo);
        validateSkuId(skuId);
        if (check == null || (check != 0 && check != 1)) {
            throw new IllegalArgumentException("check 参数只能为 0 或 1");
        }
        assertRedisAvailable();
        String cartKey = cartKey(userInfo);
        List<String> keys = Arrays.asList(cartKey, sortedKey(cartKey));
        executeScript(CHECK_CART_SCRIPT, keys,
                skuId.toString(), String.valueOf(check), String.valueOf(CART_TTL_SECONDS));
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public void changeCartItemNumber(UserInfo userInfo, Long skuId, Integer number) {
        validateUserInfo(userInfo);
        validateSkuId(skuId);
        if (number == null || number < 1) {
            // 数量最小为 1：不允许通过改数量接口隐式删除商品，删除只走 deleteCartItemBySkuId
            throw new IllegalArgumentException("数量必须在 1~" + MAX_CART_ITEM_NUMBER + " 之间");
        }
        int targetNumber = Math.min(number, MAX_CART_ITEM_NUMBER);
        assertRedisAvailable();
        String cartKey = cartKey(userInfo);
        List<String> keys = Arrays.asList(cartKey, sortedKey(cartKey));
        executeScript(CHANGE_NUMBER_SCRIPT, keys, skuId.toString(), String.valueOf(targetNumber),
                String.valueOf(CART_TTL_SECONDS), String.valueOf(MAX_CART_ITEM_NUMBER));
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public void deleteCartItemBySkuId(UserInfo userInfo, Long skuId) {
        validateUserInfo(userInfo);
        validateSkuId(skuId);
        assertRedisAvailable();
        String cartKey = cartKey(userInfo);
        List<String> keys = Arrays.asList(cartKey, sortedKey(cartKey));
        executeScript(DELETE_CART_SCRIPT, keys,
                skuId.toString(), String.valueOf(CART_TTL_SECONDS));
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public List<CartItem> getCheckedCartItems(UserInfo userInfo) {
        if (userInfo == null || !StringUtils.hasText(userInfo.getUserId())) {
            throw new IllegalArgumentException("结算接口缺少 userId");
        }
        List<CartItem> cartItems = doGetUserCart(userInfo).getCartItems();
        if (CollectionUtils.isEmpty(cartItems)) {
            return Collections.emptyList();
        }
        return cartItems.stream()
                .filter(item -> Boolean.TRUE.equals(item.getCheck()))
                .peek(item -> {
                    // 结算前不沿用 Redis 里的旧价，按商品服务实时价刷新
                    BigDecimal currentPrice = skuClient.findPriceBySkuId(item.getSkuId());
                    if (currentPrice != null) {
                        item.setPrice(currentPrice);
                    }
                })
                .collect(Collectors.toList());
    }

    private String cartKey(UserInfo userInfo) {
        validateUserInfo(userInfo);
        return StringUtils.hasText(userInfo.getUserId())
                ? CART_PREFIX + userInfo.getUserId()
                : CART_PREFIX + userInfo.getUserKey();
    }

    private String sortedKey(String cartKey) {
        return cartKey + SORTED_SUFFIX;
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
