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
import org.twiglau.shop.common.vo.CartUpdateVO;
import org.twiglau.shop.common.vo.UserInfo;
import org.twiglau.shop.productcartweb.exception.CartServiceUnavailableException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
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
    /** 单车最大商品种类数，防止恶意刷购物车撑大内存 */
    private static final int MAX_CART_ITEMS = 100;
    /** add_cart.lua 返回该标记表示购物车种类数已达上限 */
    private static final String CART_FULL_RESULT = "CART_FULL";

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
    /** BigDecimal 以字符串写入 Redis，避免 Lua cjson 的 double 精度损失与标度变化 */
    private final Gson gson = new GsonBuilder()
            .registerTypeAdapter(BigDecimal.class, (JsonSerializer<BigDecimal>) (src, typeOfSrc, context) ->
                    new JsonPrimitive(src.toPlainString()))
            .create();

    public ProductCartServiceImpl(SKUClient skuClient, RedisUtils redisUtils) {
        this.skuClient = skuClient;
        this.redisUtils = redisUtils;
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
            return redisUtils.executeScript(script, keys, (Object[]) args);
        } catch (Exception e) {
            log.warn("购物车 Lua 脚本执行失败, keys={}", keys, e);
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试", e);
        }
    }

    /**
     * Redis 探活：RedisUtils 大部分方法吞掉异常并返回 false/null，无法区分「无数据」与「服务不可用」。
     * 这里调用 RedisUtils.ping() 发一次 PING，连接失败/超时会显式抛出，触发熔断与友好提示。
     */
    private void assertRedisAvailable() {
        try {
            redisUtils.ping();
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
        // 加购前校验库存：没有可用库存的商品不允许加入购物车
        assertSkuInStock(skuId);
        CartItem newItem = new CartItem();
        BeanUtils.copyProperties(skuInfo, newItem);
        newItem.setSkuId(skuId);
        newItem.setPrice(skuInfo.getPrice() == null ? BigDecimal.ZERO : BigDecimal.valueOf(skuInfo.getPrice()));
        newItem.setNumber(addNum);
        newItem.setCheck(true);
        newItem.setStock(true);

        List<String> keys = Arrays.asList(cartKey, sortedKey(cartKey));
        String updatedJson = executeScript(ADD_CART_SCRIPT, keys,
                field, String.valueOf(addNum), gson.toJson(newItem),
                String.valueOf(CART_TTL_SECONDS), String.valueOf(MAX_CART_ITEM_NUMBER),
                String.valueOf(MAX_CART_ITEMS));
        if (CART_FULL_RESULT.equals(updatedJson)) {
            throw new IllegalArgumentException("购物车商品种类已达上限（最多 " + MAX_CART_ITEMS + " 种）");
        }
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
        doChangeCartItemNumber(userInfo, skuId, number);
    }

    @Override
    @CircuitBreaker(name = "cartRedis")
    public CartUpdateVO changeCartItemNumberAndGet(UserInfo userInfo, Long skuId, Integer number) {
        doChangeCartItemNumber(userInfo, skuId, number);
        Cart cart = doGetUserCart(userInfo);
        CartItem changed = cart.getCartItems() == null ? null : cart.getCartItems().stream()
                .filter(item -> skuId.equals(item.getSkuId()))
                .findFirst()
                .orElse(null);
        CartUpdateVO result = new CartUpdateVO();
        result.setSkuId(skuId);
        result.setNumber(changed == null ? 0 : changed.getNumber());
        result.setSubtotal(changed == null ? BigDecimal.ZERO : changed.getSubtotal());
        result.setTotalNumber(cart.getTotalNumber());
        result.setTotalPrice(cart.getTotalPrice());
        return result;
    }

    /**
     * 修改数量的实际逻辑（仅供同类内复用，避免通过代理自调用造成熔断重复计数）：
     * 校验身份/参数/库存后执行原子脚本，数量限制 1~99。
     */
    private void doChangeCartItemNumber(UserInfo userInfo, Long skuId, Integer number) {
        validateUserInfo(userInfo);
        validateSkuId(skuId);
        if (number == null || number < 1) {
            // 数量最小为 1：不允许通过改数量接口隐式删除商品，删除只走 deleteCartItemBySkuId
            throw new IllegalArgumentException("数量必须在 1~" + MAX_CART_ITEM_NUMBER + " 之间");
        }
        int targetNumber = Math.min(number, MAX_CART_ITEM_NUMBER);
        assertRedisAvailable();
        String cartKey = cartKey(userInfo);
        // 改数量前同样校验商品库存，避免把无货商品数量改大
        assertSkuInStock(skuId);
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
        List<CartItem> checked = cartItems.stream()
                .filter(item -> Boolean.TRUE.equals(item.getCheck()))
                .collect(Collectors.toList());
        if (checked.isEmpty()) {
            return Collections.emptyList();
        }
        // 批量刷新实时价与库存：两次 Feign 调用替代逐项查询的 N+1，失败时整体降级为 503
        List<Long> skuIds = checked.stream().map(CartItem::getSkuId).collect(Collectors.toList());
        Map<Long, BigDecimal> priceMap;
        try {
            priceMap = skuClient.findPriceMap(skuIds);
        } catch (Exception e) {
            log.warn("结算刷新商品价格失败, skuIds={}", skuIds, e);
            throw new CartServiceUnavailableException("商品服务暂时不可用，请稍后重试", e);
        }
        Map<Long, Boolean> stockMap = querySkuStock(skuIds);
        for (CartItem item : checked) {
            BigDecimal currentPrice = priceMap == null ? null : priceMap.get(item.getSkuId());
            if (currentPrice != null) {
                item.setPrice(currentPrice);
            }
            // 库存不足标记给订单模块，由下单锁定库存时最终判定
            item.setStock(Boolean.TRUE.equals(stockMap.get(item.getSkuId())));
        }
        return checked;
    }

    /** 批量查询库存：返回 skuId -> 是否有可用库存；商品服务不可用时抛业务异常 */
    private Map<Long, Boolean> querySkuStock(List<Long> skuIds) {
        try {
            Map<Long, Boolean> stockMap = skuClient.getSkuStock(skuIds);
            return stockMap == null ? Collections.<Long, Boolean>emptyMap() : stockMap;
        } catch (Exception e) {
            log.warn("查询商品库存失败, skuIds={}", skuIds, e);
            throw new CartServiceUnavailableException("商品服务暂时不可用，请稍后重试", e);
        }
    }

    /** 单个商品库存校验：无可用库存抛出业务异常，由控制器/降级处理器转成提示 */
    private void assertSkuInStock(Long skuId) {
        Map<Long, Boolean> stockMap = querySkuStock(Collections.singletonList(skuId));
        if (!Boolean.TRUE.equals(stockMap.get(skuId))) {
            throw new IllegalArgumentException("商品暂无库存，skuId=" + skuId);
        }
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

    /**
     * 读路径健壮化：
     * 1. 一次 HMGET 取回全部购物项 JSON（替代逐个 HGET 的 N+1 往返）；
     * 2. 单个脏 JSON 解析失败只跳过并告警，不让整个购物车 500；
     * 3. sorted 中指向不存在 hash 的孤儿 skuId 顺手从 sorted 清理，避免列表越积越长。
     */
    private List<CartItem> getCartItemsByUser(String cartKey) {
        String sortedKey = sortedKey(cartKey);
        List<String> sortedSkuIds;
        try {
            sortedSkuIds = redisUtils.listAll(sortedKey);
        } catch (Exception e) {
            log.warn("读取购物车 sorted 失败, key={}", sortedKey, e);
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试", e);
        }
        if (CollectionUtils.isEmpty(sortedSkuIds)) {
            return new ArrayList<>();
        }

        List<String> rawJsonList;
        try {
            rawJsonList = redisUtils.hmget(cartKey, sortedSkuIds);
        } catch (Exception e) {
            log.warn("HMGET 购物车 hash 失败, key={}", cartKey, e);
            throw new CartServiceUnavailableException("购物车服务暂时不可用，请稍后重试", e);
        }

        List<CartItem> items = new ArrayList<>();
        List<String> orphanSkuIds = new ArrayList<>();
        for (int i = 0; i < sortedSkuIds.size(); i++) {
            String skuId = sortedSkuIds.get(i);
            String rawJson = rawJsonList == null || i >= rawJsonList.size() ? null : rawJsonList.get(i);
            if (rawJson == null) {
                // hash 中不存在该 field：sorted 里的孤儿条目
                orphanSkuIds.add(skuId);
                continue;
            }
            try {
                CartItem item = gson.fromJson(rawJson, CartItem.class);
                if (item == null || item.getSkuId() == null) {
                    orphanSkuIds.add(skuId);
                    continue;
                }
                items.add(item);
            } catch (Exception e) {
                // 脏 JSON 跳过并告警，同时记入待清理列表，避免每次读取都重复解析失败
                log.warn("购物车 JSON 解析失败，跳过脏数据, cartKey={}, skuId={}, raw={}",
                        cartKey, skuId, rawJson, e);
                orphanSkuIds.add(skuId);
            }
        }

        if (!orphanSkuIds.isEmpty()) {
            log.warn("清理购物车 sorted 中的孤儿/脏数据条目, cartKey={}, orphans={}", cartKey, orphanSkuIds);
            try {
                for (String orphanSkuId : orphanSkuIds) {
                    // 同时清理 hash 中可能残留的脏 field（不存在时 hdel 为空操作）
                    redisUtils.hdel(cartKey, orphanSkuId);
                    redisUtils.lrem(sortedKey, orphanSkuId);
                }
            } catch (Exception e) {
                // 清理失败不影响本次读取结果，下次访问再尝试
                log.warn("清理购物车孤儿条目失败, sortedKey={}", sortedKey, e);
            }
        }
        return items;
    }
}
