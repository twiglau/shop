package org.twiglau.shop.common.mapper.custom;



import org.apache.ibatis.annotations.Param;
import org.twiglau.shop.common.mapper.SkuInfoMapper;
import org.twiglau.shop.common.pojo.SkuInfo;

import java.util.List;

public interface SkuInfoCustomMapper extends SkuInfoMapper {
    /**
     *
     * @param spuId
     * @return 根据spuId查询其下所有的sku与它的销售属性值的映射
     */
    List<SkuInfo> selectSkuSaleAttrValuesBySpuId(@Param("spuId") Long spuId);


    /**
     * 根据销售属性值组合反查 skuId
     *
     * @param spuId    商品 id，传了可以只在该商品的 sku 范围内分组，显著减少扫描量；可为 null
     * @param valueKey 已按升序、以 # 拼接的属性值 id 串（如 "12#13"），由调用方保证顺序
     * @return 匹配的 skuId，没有匹配返回 null
     */
    String selectBySaleAttrValueIds(@Param("spuId") Long spuId, @Param("valueKey") String valueKey);
}
