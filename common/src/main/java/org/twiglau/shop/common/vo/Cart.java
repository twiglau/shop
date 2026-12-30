package org.twiglau.shop.common.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.List;

/**
 * 购物车聚合视图：购物项列表 + 已选中商品的件数/总价。
 * <p>totalType / totalNumber / totalPrice 由 getter 实时计算，避免与 Redis 中数据不同步。</p>
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class Cart {

    /** 所有购物项（按加入顺序） */
    private List<CartItem> cartItems;

    /** 商品种类数 */
    private Integer totalType;

    /** 已勾选商品总件数 */
    private Integer totalNumber;

    /** 已勾选商品总金额 */
    private BigDecimal totalPrice;

    /** 减免金额 */
    private BigDecimal reducedPrice = new BigDecimal("0");

    public Integer getTotalType() {
        return CollectionUtils.isEmpty(cartItems) ? 0 : cartItems.size();
    }

    public Integer getTotalNumber() {
        if (CollectionUtils.isEmpty(cartItems)) {
            return 0;
        }
        return cartItems.stream()
                .filter(item -> Boolean.TRUE.equals(item.getCheck()))
                .map(CartItem::getNumber)
                .reduce(0, Integer::sum);
    }

    public BigDecimal getTotalPrice() {
        if (CollectionUtils.isEmpty(cartItems)) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = cartItems.stream()
                .filter(item -> Boolean.TRUE.equals(item.getCheck()))
                .map(CartItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return total.subtract(reducedPrice == null ? BigDecimal.ZERO : reducedPrice);
    }
}
