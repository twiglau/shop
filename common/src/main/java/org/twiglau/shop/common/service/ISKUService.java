package org.twiglau.shop.common.service;

import org.twiglau.shop.common.exception.LockStockException;
import org.twiglau.shop.common.pojo.SkuInfo;
import org.twiglau.shop.common.vo.OrderItem;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface ISKUService {

    /**
     * 保存SKU信息
     * @param skuInfo
     */
    void saveSkuInfo(SkuInfo skuInfo);

    /**
     * 根据SKUid查询商品SKU信息
     * @param skuInfoId
     * @return
     */
    SkuInfo findBySkuInfoId(Integer skuInfoId);

    /**
     *
     * @param spuId
     * @return 根据spuId查询其下所有 sku与它的销售属性值 的映射
     */
    Map<String,Long> findSkuSaleAttrValuesBySpuId(Long spuId);

    /**
     * 根据三级分类Id查询所有的skuInfo
     * @param catalog3Id
     * @return
     */
    List<SkuInfo> findAll(Long catalog3Id);

    /**
     * 首页推荐商品：按 id 升序取前 limit 个 SKU
     */
    List<SkuInfo> findHomeSkuList(int limit);

    /**
     * 列表页商品查询：支持关键词模糊匹配与一/二/三级分类筛选，条件都可选
     */
    List<SkuInfo> searchSku(String keyword, Integer catalog1Id, Integer catalog2Id, Long catalog3Id);

    /**
     * 根据销售属性值组合反查 skuId
     *
     * @param spuId            商品 id，传了可以只在该商品的 sku 范围内匹配；可为 null
     * @param saleAttrValueIds 用户选择的销售属性值 id 集合，顺序不限（内部会去重并按升序拼接）
     * @return 匹配的 skuId，没有匹配返回 null
     */
    String selectSkuIdByValueIds(Long spuId, List<Long> saleAttrValueIds);

    /***
     * 根据skuId查询价格
     * @param skuId
     * @return
     */
    BigDecimal findPriceBySkuId(Long skuId);

    /**
     * 批量查询 sku 价格（结算刷新购物车价格时避免逐个 Feign N+1）
     * @param skuIds 待查询的 skuId 列表
     * @return skuId -> 价格；不存在或没有价格的 sku 不出现在结果中
     */
    Map<Long, BigDecimal> findPriceMap(List<Long> skuIds);

    /**
     * 根据skuIds获取每个sku库存状态
     * 128=true  128号商品有库存
     * 132=false 132号商品没有库存
     * @param skuIds
     * @return
     */
    Map<Long,Boolean> getSkuStock(List<Long> skuIds);

    /**
     * 每个购物项都要去锁定库存
     * @param orderItemList
     */
    void orderLockStock(List<OrderItem> orderItemList) throws LockStockException;

    /**
     * 根据订单号解锁库存（关单/超时未支付时调用）。
     * 通过工作单明细的 lock_status 条件更新保证幂等：重复调用只会解锁一次。
     *
     * @param orderId 订单 id
     */
    void orderUnlockStock(Long orderId);

}
