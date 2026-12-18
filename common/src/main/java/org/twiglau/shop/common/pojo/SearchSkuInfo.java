package org.twiglau.shop.common.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;

import java.util.List;

/**
 * ES 索引 POJO —— shop 索引中的文档。
 * 字段映射会自动在首次启动时写入 ES（无需手动 PUT mapping）。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Document(indexName = "shop")
public class SearchSkuInfo {

    /** ES 文档 ID（也是 sku 的业务 id） */
    @Id
    private Long id;

    /** 价格 —— 数值型，支持 range 过滤和数值排序 */
    @Field(type = FieldType.Double)
    private Double price;

    /** SKU 名称 —— text + IK 分词（索引和搜索都走 IK） */
    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String skuName;

    /** SKU 描述 —— 同上，漏了 analyzer 会默认 standard 分词器导致中文搜不到 */
    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String skuDesc;

    /** 三级分类 ID —— Long 类型，range 过滤 */
    @Field(type = FieldType.Long)
    private Long catalog3Id;

    /** 默认图片 —— keyword 类型，精确匹配 */
    @Field(type = FieldType.Keyword)
    private String skuDefaultImg;

    /** SKU 平台属性（ES 里存成 object 数组） */
    @Field(type = FieldType.Object)
    private List<SkuAttrValue> skuAttrValueList;
}
