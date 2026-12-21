package org.twiglau.shop.common.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.cloud.openfeign.SpringQueryMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.twiglau.shop.common.pojo.SearchSkuInfo;
import org.twiglau.shop.common.vo.PageResult;
import org.twiglau.shop.common.vo.ShopSearchQuery;

/**
 * 搜索服务 Feign 客户端：对应 shop-search-provider 的 SearchSkuInfoController。
 * <p>GET 请求的 POJO 参数必须用 @SpringQueryMap 展开成 query string，
 * 否则 Feign 会把 POJO 当成请求体或直接报错。</p>
 */
@FeignClient(name = "shop-search-provider", contextId = "shopSearchClient")
public interface ShopSearchClient {

    @GetMapping("/shop/product/searchByParams")
    PageResult<SearchSkuInfo> searchByParams(@SpringQueryMap ShopSearchQuery shopSearchQuery);
}
