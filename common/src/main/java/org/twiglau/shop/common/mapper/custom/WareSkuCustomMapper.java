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
     * 根据skuId以及wareId来解锁库存
     * @param skuId
     * @param wareId
     * @param num
     */
    void releaseStock(@Param("skuId") Long skuId,@Param("wareId") Long wareId, @Param("num") Integer num);
}
