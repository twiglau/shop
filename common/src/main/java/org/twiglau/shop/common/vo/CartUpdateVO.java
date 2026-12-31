package org.twiglau.shop.common.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 修改购物车数量后的增量结果：供步进器 AJAX 接口一次返回最新数量、小计与整车汇总，
 * 避免前后端分别查询造成多次熔断统计与多次 Redis 往返。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class CartUpdateVO {

    /** 被修改的 skuId */
    private Long skuId;

    /** 服务端最终数量（已做 1~99 截断） */
    private Integer number;

    /** 该购物项小计（单价 × 数量，由 CartItem 计算） */
    private BigDecimal subtotal;

    /** 已勾选商品总件数 */
    private Integer totalNumber;

    /** 已勾选商品总价 */
    private BigDecimal totalPrice;
}
