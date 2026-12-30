package org.twiglau.shop.productcartweb.service.impl;

import com.google.gson.Gson;
import org.springframework.beans.BeanUtils;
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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 购物车服务实现：未登录用 cart:{userKey}，登录后用 cart:{userId}，
 * 首次访问登录车时把临时车合并进来（同 SKU 数量叠加、顺序重排、删除临时车）。
 */
@Service
public class ProductCartServiceImpl implements IProductCartService {

    private static final String CART_PREFIX = "cart:";
    private static final String SORTED_SUFFIX = ":sorted";

    private final SKUClient skuClient;
    private final RedisUtils redisUtils;
    private final Gson gson = new Gson();

    public ProductCartServiceImpl(SKUClient skuClient, RedisUtils redisUtils) {
        this.skuClient = skuClient;
        this.redisUtils = redisUtils;
    }

    @Override
    public CartItem addToCart(UserInfo userInfo, Long skuId, Integer num) {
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

        redisUtils.hset(cartKey, field, gson.toJson(cartItem));
        redisUtils.lpush(sortedKey(cartKey), field);
        return cartItem;
    }

    @Override
    public Cart getUserCart(UserInfo userInfo) {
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
     * 合并临时购物车到登录购物车：
     * 1. 临时车按加入顺序（sorted 逆序）逐项合并，同 SKU 数量叠加、勾选状态取并集；
     * 2. 同步 sorted 顺序，使临时车商品排在登录车商品之前；
     * 3. 删除临时车 hash 与 sorted，避免重复合并。
     */
    private void mergeTempCart(UserInfo userInfo) {
        String tempKey = CART_PREFIX + userInfo.getUserKey();
        String tempSortedKey = sortedKey(tempKey);
        List<String> tempSortedSkuIds = redisUtils.listAll(tempSortedKey);
        if (CollectionUtils.isEmpty(tempSortedSkuIds)) {
            return;
        }

        String userCartKey = CART_PREFIX + userInfo.getUserId();
        String userSortedKey = sortedKey(userCartKey);

        for (int i = tempSortedSkuIds.size() - 1; i >= 0; i--) {
            String skuId = tempSortedSkuIds.get(i);
            Object tempJson = redisUtils.hget(tempKey, skuId);
            if (tempJson == null) {
                continue;
            }
            CartItem tempItem = gson.fromJson(tempJson.toString(), CartItem.class);
            if (tempItem == null || tempItem.getSkuId() == null) {
                continue;
            }

            Object userJson = redisUtils.hget(userCartKey, skuId);
            if (userJson == null) {
                redisUtils.hset(userCartKey, skuId, gson.toJson(tempItem));
            } else {
                CartItem userItem = gson.fromJson(userJson.toString(), CartItem.class);
                userItem.setNumber(userItem.getNumber() + tempItem.getNumber());
                userItem.setCheck(Boolean.TRUE.equals(userItem.getCheck()) || Boolean.TRUE.equals(tempItem.getCheck()));
                redisUtils.hset(userCartKey, skuId, gson.toJson(userItem));
            }

            redisUtils.lrem(userSortedKey, skuId);
            redisUtils.lpush(userSortedKey, skuId);
        }

        redisUtils.del(tempKey, tempSortedKey);
    }

    @Override
    public void checkCartItem(UserInfo userInfo, Long skuId, Integer check) {
        CartItem cartItem = getCartItemBySkuId(cartKey(userInfo), skuId);
        if (cartItem == null) {
            return;
        }
        cartItem.setCheck(check != null && check == 1);
        redisUtils.hset(cartKey(userInfo), skuId.toString(), gson.toJson(cartItem));
    }

    @Override
    public void changeCartItemNumber(UserInfo userInfo, Long skuId, Integer number) {
        String cartKey = cartKey(userInfo);
        if (number == null || number <= 0) {
            deleteCartItemBySkuId(userInfo, skuId);
            return;
        }
        CartItem cartItem = getCartItemBySkuId(cartKey, skuId);
        if (cartItem == null) {
            return;
        }
        cartItem.setNumber(number);
        redisUtils.hset(cartKey, skuId.toString(), gson.toJson(cartItem));
    }

    @Override
    public void deleteCartItemBySkuId(UserInfo userInfo, Long skuId) {
        String cartKey = cartKey(userInfo);
        redisUtils.hdel(cartKey, skuId.toString());
        redisUtils.lrem(sortedKey(cartKey), skuId.toString());
    }

    @Override
    public List<CartItem> getCheckedCartItems(UserInfo userInfo) {
        List<CartItem> cartItems = getUserCart(userInfo).getCartItems();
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
