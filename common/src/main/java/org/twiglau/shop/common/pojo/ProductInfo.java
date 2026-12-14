package org.twiglau.shop.common.pojo;


import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.util.List;

/**
 * ProductInfo
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class ProductInfo implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * 商品id
     */
    private Long id;

    private @JsonProperty("spuName") String productName;

    /**
     * 商品描述(后台简述）
     */
    private String description;

    /**
     * 三级分类id
     */
    private Long catalog3Id;

    /**
     * 品牌id
     */
    private Long tmId;


    /**
     * 接收页面提交的图片(新增)
     */
    @JsonProperty("spuImageList")
    List<ProductImage> productImageList;

    /**
     * 存储SPU对应的销售属性(新增)
     */
    @JsonProperty("spuSaleAttrList")
    List<ProductSaleAttr> productSaleAttrList;

    /**
     * 品牌(新增)
     */
    private Brand brand;

}