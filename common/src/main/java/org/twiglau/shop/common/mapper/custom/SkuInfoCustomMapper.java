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


    String selectBySaleAttrValueIds(@Param("saleAttrValueIds") String saleAttrValueIds);
}
