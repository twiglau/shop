package org.twiglau.shop.common.service;

import org.twiglau.shop.common.pojo.BaseSaleAttr;

import java.util.List;

public interface IBaseSaleAttrService {

    /**
     * 查询商品基本销售属性(baseSaleAttr表)
     * @return
     */
    List<BaseSaleAttr> findAllBaseSaleAttr();
}
