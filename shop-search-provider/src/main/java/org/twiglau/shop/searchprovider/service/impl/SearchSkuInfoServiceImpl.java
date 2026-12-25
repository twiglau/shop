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

/**
 * SKU 搜索服务实现 —— 商品搜索页的查询核心。
 *
 * <p>职责：把页面查询参数（关键字 / 三级分类 / 平台属性值 / 分页 / 排序）
 * 翻译成一条 Elasticsearch 查询并执行，再把结果重新封装成 {@link PageResult}：
 * <ul>
 *   <li>命中文档 → 分页列表（高亮字段回填到文档对象）</li>
 *   <li>terms 聚合 → 可选属性值 valueId 列表（供页面属性筛选栏回显）</li>
 * </ul>
 *
 * <p>技术栈：Spring Boot 2.7 + Spring Data Elasticsearch（SDES）4.4。
 * 这里用的是 SDES 4.x 的「原生查询」API 体系：
 * {@link NativeSearchQueryBuilder} 组装 Query → {@link ElasticsearchRestTemplate#search} 执行，
 * 底层走 RestHighLevelClient。
 */
@Service
@RequiredArgsConstructor
public class SearchSkuInfoServiceImpl implements ISearchSkuInfoService {

    private static final String SKU_NAME_FIELD = "skuName";
    /** 平台属性值 id 在 ES 中的嵌套路径（object 数组下的字段） */
    private static final String VALUE_ID_FIELD = "skuAttrValueList.valueId";
    /** 聚合名称，取聚合结果时按这个名字查找 */
    private static final String VALUE_ID_AGG = "groupby_valueId";

    /**
     * Boot 2.7 + SDES 4.4 自动配置注入的模板类（底层 RestHighLevelClient）。
     * 注意别和两种名字相近的类搞混：
     *   - 旧版 ElasticsearchTemplate（Transport Client，已废弃）
     *   - 新版 co.elastic.clients.elasticsearch.ElasticsearchClient（Boot 3.x / SDES 5.x）
     */
    private final ElasticsearchRestTemplate elasticsearchRestTemplate;

    /**
     * 按条件搜索 SKU。
     *
     * @param searchQuery 页面查询参数（继承 SearchSkuInfo，额外带 keyword / valueIds / 分页字段）
     * @return 分页数据 + 总条数/总页数 + 可选属性值列表
     */
    @Override
    public PageResult<SearchSkuInfo> searchByParams(ShopSearchQuery searchQuery) {
        // 1. 构造查询条件：NativeSearchQueryBuilder 是 SDES 4.x 组装原生查询的入口，
        //    最终 build() 得到 NativeSearchQuery（Query 接口实现），传给 template.search()。
        NativeSearchQueryBuilder queryBuilder = new NativeSearchQueryBuilder();

        // boolQuery：布尔查询，把多个条件组合起来。
        // 下面统一用 filter 而不是 must：filter 不计算相关性评分（_score）、结果可被 ES 缓存，
        // 纯「是否匹配」的筛选场景性能更好；must 用于需要按匹配程度打分排序的场景。
        BoolQueryBuilder boolQueryBuilder = QueryBuilders.boolQuery();

        // 三级分类 id —— termQuery：精确匹配，走倒排索引，不对字段值分词（keyword/数值字段适用）
        if (searchQuery.getCatalog3Id() != null) {
            boolQueryBuilder.filter(QueryBuilders.termQuery("catalog3Id", searchQuery.getCatalog3Id()));
        }

        // 关键字 —— queryStringQuery 会按字段配置的 searchAnalyzer（skuName 配的是 ik_smart）
        // 对输入分词后匹配；.field(...) 指定只查 skuName，不跨字段。
        if (StringUtils.hasText(searchQuery.getKeyword())) {
            boolQueryBuilder.filter(QueryBuilders.queryStringQuery(searchQuery.getKeyword()).field(SKU_NAME_FIELD));
        }

        // 平台属性值 —— 每个 valueId 一个 termQuery 累加进 filter。
        // 多个 filter 之间是 AND 关系，即「选了 N 个值就必须同时命中 N 个」，实现属性筛选取交集。
        if (!CollectionUtils.isEmpty(searchQuery.getValueIds())) {
            searchQuery.getValueIds().forEach(valueId ->
                    boolQueryBuilder.filter(QueryBuilders.termQuery(VALUE_ID_FIELD, valueId)));
        }
        queryBuilder.withQuery(boolQueryBuilder); // 挂到 QueryBuilder 上，对应 ES 请求体的 query 子句

        // 2. 排序 —— 对应 ES 的 sort 子句：price 在映射里是 Double 类型，可直接按数值升序。
        //    SDES 4.4 中单参数 withSort(SortBuilder) 已弃用，改用 withSorts(...)。
        queryBuilder.withSorts(SortBuilders.fieldSort("price").order(SortOrder.ASC));

        // 3. 高亮 —— 对应 ES 的 highlight：命中词用 <font> 标签包裹。
        // 注意：SDES 不会自动把高亮片段写回文档对象，必须到第 7 步手动回填。
        // （高亮值是 HTML 片段，前端需按 HTML 渲染；标签写死在此处，属 demo 简化做法。）
        queryBuilder.withHighlightFields(new HighlightBuilder.Field(SKU_NAME_FIELD)
                .preTags("<font style='color:red'>")
                .postTags("</font>"));

        // 4. 分页 —— 对应 ES 的 from/size。
        // Spring Data 的 PageRequest 页码从 0 开始，而页面 currentPage 从 1 开始，所以要减 1。
        int currentPage = searchQuery.getCurrentPage() == null ? 1 : searchQuery.getCurrentPage();
        int pageSize = searchQuery.getPageSize() == null ? 8 : searchQuery.getPageSize();
        queryBuilder.withPageable(PageRequest.of(currentPage - 1, pageSize));

        // 5. 聚合 —— terms 聚合：按 valueId 分桶统计文档数，供页面属性筛选栏展示可选值。
        // terms 聚合 size 默认只有 10 个桶，属性值多时必须调大，否则只能拿到前 10 个 valueId。
        // addAggregation(...) 已弃用，改用 withAggregations(...)。
        queryBuilder.withAggregations(AggregationBuilders.terms(VALUE_ID_AGG)
                .field(VALUE_ID_FIELD)
                .size(Integer.MAX_VALUE));

        // 6. 执行查询 —— search(Query, Class<T>)：
        //    参数1：上面组装好的原生查询；参数2：命中的 _source 反序列化成哪个类（这里是 SearchSkuInfo）。
        //    返回 SearchHits<T>，其中同时装着命中列表、总命中数和聚合结果。
        SearchHits<SearchSkuInfo> searchHits =
                elasticsearchRestTemplate.search(queryBuilder.build(), SearchSkuInfo.class);

        // 7. 高亮回填 —— 每个 SearchHit 代表一条命中文档：
        //    getContent() 是反序列化后的文档对象，getHighlightFields() 是高亮字段（空表示无高亮）。
        //    getHighlightField() 返回 List<String>，用 String.join 拼接片段后覆盖回 skuName
        //    （旧写法 .stream().collect(Collectors.joining()) 冗余，这里简化）。
        searchHits.getSearchHits().stream()
                .filter(hit -> !CollectionUtils.isEmpty(hit.getHighlightFields()))
                .forEach(hit -> hit.getContent().setSkuName(
                        String.join("", hit.getHighlightField(SKU_NAME_FIELD))));

        // 从 SearchHit 中取出真实文档对象，组成当前页数据
        List<SearchSkuInfo> pageData = searchHits.getSearchHits().stream()
                .map(SearchHit::getContent)
                .collect(Collectors.toList());

        // 8. 封装分页结果 —— getTotalHits() 是 ES 返回的总命中数（long），除以页大小得到总页数。
        //    (total + pageSize - 1) / pageSize 是整数除法实现向上取整的常用写法。
        long totalCount = searchHits.getTotalHits();
        PageResult<SearchSkuInfo> pageResult = new PageResult<>();
        pageResult.setPageData(pageData);
        pageResult.setTotalCount(totalCount);
        pageResult.setTotalPage((totalCount + pageSize - 1) / pageSize);

        // 9. 解析聚合结果 —— SDES 4.4 中 getAggregations() 返回的是 AggregationsContainer，
        //    需先 .aggregations() 解包成 ES 原生 Aggregations，再按名称取出 ParsedTerms；
        //    每个 bucket（桶）的 key 就是 valueId，桶的 docCount 是命中数量（这里只取 key）。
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
