package org.twiglau.shop.common.mapper.custom;


import org.apache.ibatis.annotations.Param;
import org.twiglau.shop.common.mapper.WareSkuMapper;

import java.util.List;
import java.util.Map;

public interface WareSkuCustomMapper extends WareSkuMapper {
    /**
     * 根据skuId来获取当前sku的库存信息
     * @param skuId
     * @return
     */
    Long getSkuStock(@Param("skuid") Long skuId);

    /**
     * 批量查询多个 sku 的可用库存（总库存 - 已锁定），多仓库自动累加
     * <p>每行两个 key：skuId（Long）、available（BigDecimal），没有库存记录的 sku 不会出现在结果中</p>
     *
     * @param skuIds sku 主键集合，调用方需保证非空
     * @return 列表，每项为 Map
     */
    List<Map<String, Object>> getSkuStockBatch(@Param("skuIds") List<Long> skuIds);


    /**
     * 根据skuId以及wareId来解锁库存。
     * 仅当该仓库已锁定数量充足时才扣减，判断与扣减在同一条 UPDATE 中完成。
     * IFNULL 防止 stock_locked 为 NULL 时静默失败。
     *
     * @param skuId  sku 主键
     * @param wareId 仓库 id
     * @param num    解锁数量
     * @return 影响行数：1=解锁成功，0=已锁定数量不足或记录不存在
     */
    int releaseStock(@Param("skuId") Long skuId,@Param("wareId") Long wareId, @Param("num") Integer num);

    /**
     * 原子锁定库存：仅当该仓库可用库存（stock - stock_locked）充足时才累加 locked。
     * 返回影响行数：1=锁定成功，0=库存不足或仓库不存在。
     * 判断与累加在同一条 UPDATE 中完成，避免并发超卖。
     *
     * @param skuId   sku 主键
     * @param wareId  仓库 id
     * @param num     锁定数量
     * @return 影响行数
     */
    int lockStock(@Param("skuId") Long skuId, @Param("wareId") Long wareId, @Param("num") Integer num);
}
