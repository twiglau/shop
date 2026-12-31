package org.twiglau.shop.common.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.twiglau.shop.common.pojo.BaseCatalog1;
import org.twiglau.shop.common.pojo.BaseCatalog2;
import org.twiglau.shop.common.pojo.BaseCatalog3;
import org.twiglau.shop.common.vo.CatalogNode;

import java.util.List;

/**
 * 商品分类 Feign 客户端（对应 shop-product-provider 的 ProductCategoryController）。
 * <p>分类接口与 SKU/SPU 客户端共用同一个商品服务，因此必须用独立 contextId，
 * 避免 FeignClientSpecification 重名冲突。</p>
 */
@FeignClient(name = "shop-product-provider", contextId = "productCategoryClient")
public interface ProductCategoryClient {

    /** 查询所有一级分类 */
    @PostMapping("/shop/product/getCatalog1")
    List<BaseCatalog1> getCatalog1();

    /** 查询某个一级分类下的二级分类 */
    @PostMapping("/shop/product/getCatalog2WithCat1Id")
    List<BaseCatalog2> getCatalog2WithCat1Id(@RequestParam("catalog1Id") Integer catalog1Id);

    /** 查询某个二级分类下的三级分类 */
    @PostMapping("/shop/product/getCatalog3WithCat2Id")
    List<BaseCatalog3> getCatalog3WithCat2Id(@RequestParam("catalog2Id") Integer catalog2Id);

    /** 查询完整三级分类树，首页 hover 面板一次取回避免 N+1 调用 */
    @GetMapping("/shop/product/catalogTree")
    List<CatalogNode> getCatalogTree();
}
