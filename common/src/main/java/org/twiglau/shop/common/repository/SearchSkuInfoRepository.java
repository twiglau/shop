package org.twiglau.shop.common.repository;

import org.springframework.data.elasticsearch.repository.ElasticsearchRepository;
import org.twiglau.shop.common.pojo.SearchSkuInfo;

import java.util.List;

/**
 * Spring Data ES Repository —— 接口即可，Boot 自动生成代理实现。
 * 提供基础的 CRUD（save/findById/findAll/delete...），
 * 也可以在这加派生查询方法（findBySkuNameContaining）。
 * 复杂查询（高亮 / 聚合 / 多条件 BoolQuery）仍用 ElasticsearchRestTemplate。
 */
public interface SearchSkuInfoRepository extends ElasticsearchRepository<SearchSkuInfo, Long> {

    /** 派生查询：skuName 包含关键词（走 ik_max_word 索引分词器） */
    List<SearchSkuInfo> findBySkuNameContaining(String keyword);

    /** 按三级分类查询 */
    List<SearchSkuInfo> findByCatalog3Id(Long catalog3Id);
}
