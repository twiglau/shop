package org.twiglau.shop.searchprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.elasticsearch.index.query.BoolQueryBuilder;
import org.elasticsearch.index.query.QueryBuilders;
import org.elasticsearch.search.aggregations.AggregationBuilders;
import org.elasticsearch.search.aggregations.Aggregations;
import org.elasticsearch.search.aggregations.bucket.terms.ParsedTerms;
import org.elasticsearch.search.fetch.subphase.highlight.HighlightBuilder;
import org.elasticsearch.search.sort.SortBuilders;
import org.elasticsearch.search.sort.SortOrder;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.query.NativeSearchQueryBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.twiglau.shop.common.pojo.SearchSkuInfo;
import org.twiglau.shop.common.service.ISearchSkuInfoService;
import org.twiglau.shop.common.vo.PageResult;
import org.twiglau.shop.common.vo.ShopSearchQuery;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SearchSkuInfoServiceImpl implements ISearchSkuInfoService {

    private static final String SKU_NAME_FIELD = "skuName";
    private static final String VALUE_ID_FIELD = "skuAttrValueList.valueId";
    private static final String VALUE_ID_AGG = "groupby_valueId";

    /**
     * Boot 2.7 + SDES 4.4 自动配置：
     *   RestHighLevelClient + ElasticsearchRestTemplate
     * 不是旧版 ElasticsearchTemplate（Transport Client，已废弃），
     * 也不是新版 client.elc.ElasticsearchTemplate（Boot 3.x 才有）。
     */
    private final ElasticsearchRestTemplate elasticsearchRestTemplate;

    @Override
    public PageResult<SearchSkuInfo> searchByParams(ShopSearchQuery searchQuery) {
        // 1. 通过 NativeSearchQueryBuilder 和 BoolQueryBuilder 构造搜索条件
        NativeSearchQueryBuilder queryBuilder = new NativeSearchQueryBuilder();
        BoolQueryBuilder boolQueryBuilder = QueryBuilders.boolQuery();

        // 三级分类 id
        if (searchQuery.getCatalog3Id() != null) {
            boolQueryBuilder.filter(QueryBuilders.termQuery("catalog3Id", searchQuery.getCatalog3Id()));
        }

        // 关键字：在 skuName 上做 queryString 查询（使用字段的 ik_smart 搜索分词器）
        if (StringUtils.hasText(searchQuery.getKeyword())) {
            boolQueryBuilder.filter(QueryBuilders.queryStringQuery(searchQuery.getKeyword()).field(SKU_NAME_FIELD));
        }

        // 平台属性值筛选：多个 valueId 之间是 AND 关系
        if (!CollectionUtils.isEmpty(searchQuery.getValueIds())) {
            searchQuery.getValueIds().forEach(valueId ->
                    boolQueryBuilder.filter(QueryBuilders.termQuery(VALUE_ID_FIELD, valueId)));
        }
        queryBuilder.withQuery(boolQueryBuilder);

        // 2. 排序：价格升序
        queryBuilder.withSort(SortBuilders.fieldSort("price").order(SortOrder.ASC));

        // 3. 高亮：skuName 命中关键字标红
        queryBuilder.withHighlightFields(new HighlightBuilder.Field(SKU_NAME_FIELD)
                .preTags("<font style='color:red'>")
                .postTags("</font>"));

        // 4. 分页：PageRequest 页码从 0 开始，页面 currentPage 从 1 开始
        int currentPage = searchQuery.getCurrentPage() == null ? 1 : searchQuery.getCurrentPage();
        int pageSize = searchQuery.getPageSize() == null ? 8 : searchQuery.getPageSize();
        queryBuilder.withPageable(PageRequest.of(currentPage - 1, pageSize));

        // 5. 聚合：按 valueId 分组统计，供页面属性筛选栏使用
        queryBuilder.addAggregation(AggregationBuilders.terms(VALUE_ID_AGG)
                .field(VALUE_ID_FIELD)
                .size(Integer.MAX_VALUE));

        // 6. 执行查询
        SearchHits<SearchSkuInfo> searchHits =
                elasticsearchRestTemplate.search(queryBuilder.build(), SearchSkuInfo.class);

        // 7. 将命中关键字的高亮 skuName 替换回文档对象
        searchHits.getSearchHits().stream()
                .filter(hit -> !CollectionUtils.isEmpty(hit.getHighlightFields()))
                .forEach(hit -> hit.getContent().setSkuName(
                        hit.getHighlightField(SKU_NAME_FIELD).stream().collect(Collectors.joining())));

        List<SearchSkuInfo> pageData = searchHits.getSearchHits().stream()
                .map(SearchHit::getContent)
                .collect(Collectors.toList());

        // 8. 封装分页结果
        long totalCount = searchHits.getTotalHits();
        PageResult<SearchSkuInfo> pageResult = new PageResult<>();
        pageResult.setPageData(pageData);
        pageResult.setTotalCount(totalCount);
        pageResult.setTotalPage((totalCount + pageSize - 1) / pageSize);

        // 9. 取出聚合结果（SDES 4.4 的 getAggregations() 是 AggregationsContainer）
        List<Integer> valueIds = Collections.emptyList();
        if (searchHits.hasAggregations() && searchHits.getAggregations() != null) {
            Object aggregations = searchHits.getAggregations().aggregations();
            if (aggregations instanceof Aggregations) {
                ParsedTerms parsedTerms = ((Aggregations) aggregations).get(VALUE_ID_AGG);
                if (parsedTerms != null) {
                    valueIds = parsedTerms.getBuckets().stream()
                            .map(bucket -> bucket.getKeyAsNumber().intValue())
                            .collect(Collectors.toList());
                }
            }
        }
        pageResult.setValueIds(valueIds);

        return pageResult;
    }
}
