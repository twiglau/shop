package org.twiglau.shop.common.service;

import org.twiglau.shop.common.pojo.SearchSkuInfo;
import org.twiglau.shop.common.vo.PageResult;
import org.twiglau.shop.common.vo.ShopSearchQuery;

/*
* 查询skuInfo
*/
public interface ISearchSkuInfoService {
    /**
     *
     * @param searchQuery 封装页面的查询参数
     * @return 从ES搜索到的相关结果
     */
    PageResult<SearchSkuInfo> searchByParams(ShopSearchQuery searchQuery);
}
