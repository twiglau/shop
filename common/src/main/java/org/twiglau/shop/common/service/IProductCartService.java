package org.twiglau.shop.common.service;

import org.twiglau.shop.common.vo.Cart;
import org.twiglau.shop.common.vo.CartItem;
import org.twiglau.shop.common.vo.CartUpdateVO;
import org.twiglau.shop.common.vo.UserInfo;

import java.util.List;

/**
 * 购物车业务接口。
 * <p>Redis 结构：Hash cart:{key} 存 skuId → CartItem JSON；
 * List cart:{key}:sorted 存 skuId 顺序（lpush 左推，listAll 从新到旧）。</p>
 */
public interface IProductCartService {

    /** 加入购物车（已存在则叠加数量并置顶） */
    CartItem addToCart(UserInfo userInfo, Long skuId, Integer num);

    /** 查询购物车；登录用户会先把临时车合并进来 */
    Cart getUserCart(UserInfo userInfo);

    /** 勾选 / 取消勾选 */
    void checkCartItem(UserInfo userInfo, Long skuId, Integer check);

    /** 修改购买数量 */
    void changeCartItemNumber(UserInfo userInfo, Long skuId, Integer number);

    /** 修改购买数量并返回最新小计与整车汇总（单次调用完成，供步进器 AJAX 接口使用） */
    CartUpdateVO changeCartItemNumberAndGet(UserInfo userInfo, Long skuId, Integer number);

    /** 删除购物项 */
    void deleteCartItemBySkuId(UserInfo userInfo, Long skuId);

    /** 结算用：取已勾选购物项，价格按商品服务实时价刷新 */
    List<CartItem> getCheckedCartItems(UserInfo userInfo);
}
