package org.twiglau.shop.searchprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate;
import org.springframework.stereotype.Service;
import org.twiglau.shop.common.pojo.SearchSkuInfo;
import org.twiglau.shop.common.service.ISearchSkuInfoService;
import org.twiglau.shop.common.vo.PageResult;
import org.twiglau.shop.common.vo.ShopSearchQuery;

@Service
@RequiredArgsConstructor
public class SearchSkuInfoServiceImpl implements ISearchSkuInfoService {

    /**
     * Boot 2.7 + SDES 4.4 自动配置：
     *   RestHighLevelClient + ElasticsearchRestTemplate
     * 不是旧版 ElasticsearchTemplate（Transport Client，已废弃），
     * 也不是新版 client.elc.ElasticsearchTemplate（Boot 3.x 才有）。
     */
    private final ElasticsearchRestTemplate elasticsearchRestTemplate;

    @Override
    public PageResult<SearchSkuInfo> searchByParams(ShopSearchQuery searchQuery) {
        return null;
    }
}
