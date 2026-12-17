package org.twiglau.shop.common.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.twiglau.shop.common.pojo.*;

import java.util.List;

/**
 * 商品服务统一客户端：聚合 SKU、SPU、平台属性、商品分类四组能力。
 *
 * <p>其中 SKU / SPU 两组方法来自父接口（依赖自定义 Contract 支持多继承），
 * 平台属性与商品分类两组方法直接声明在本接口内，不额外建子客户端。</p>
 *
 * <p>注意点：</p>
 * <ul>
 *   <li>父接口上的 {@code @FeignClient} 对子接口不生效（接口上的注解不会继承），
 *       所以这里必须再声明一次，并用独立的 contextId 避免 FeignClientSpecification 重名</li>
 *   <li>父接口不能有类级别的 {@code @RequestMapping}，否则路径会被拼到所有方法前面</li>
 *   <li>本接口方法与父接口之间不能有"同名同路径"，否则解析时报 {@code Overrides unsupported}</li>
 * </ul>
 */
@FeignClient(name = "shop-product-provider", contextId = "productClient",
        fallbackFactory = ProductClientFallbackFactory.class)
public interface ProductClient extends SKUClient, SPUClient {

    // ---------------- 平台基本属性（对应 BaseSaleAttrController） ----------------

    @PostMapping("/shop/product/baseSaleAttrList")
    List<BaseSaleAttr> findAllBaseSaleAttr();

    // ---------------- 平台属性（对应 ProductAttrInfoController） ----------------

    /**
     * 按三级分类查属性（含属性值列表）
     */
    @GetMapping("/shop/product/attrInfoListWithCatalog3Id")
    List<BaseAttrInfo> getAttrByCatalog3Id(@RequestParam("catalog3Id") Integer catalog3Id);

    /**
     * 新增或修改属性及其属性值
     */
    @PostMapping("/shop/product/saveAttrInfo")
    String saveAttrInfo(@RequestBody BaseAttrInfo baseAttrInfo);

    @PostMapping("/shop/product/getAttrValueListWithAttrId")
    List<BaseAttrValue> getAttrValueList(@RequestParam("attrId") Integer attrId);

    @PostMapping("/shop/product/getAttrByValueIds")
    List<BaseAttrInfo> getAttrByValueIds(@RequestBody List<Integer> valueIds);

    // ---------------- 商品分类（对应 ProductCategoryController） ----------------

    /**
     * 注意：服务端这三个接口都是 POST
     */
    @PostMapping("/shop/product/getCatalog1")
    List<BaseCatalog1> getCatalog1();

    @PostMapping("/shop/product/getCatalog2WithCat1Id")
    List<BaseCatalog2> getCatalog2WithCat1Id(@RequestParam("catalog1Id") Integer catalog1Id);

    @PostMapping("/shop/product/getCatalog3WithCat2Id")
    List<BaseCatalog3> getCatalog3WithCat2Id(@RequestParam("catalog2Id") Integer catalog2Id);
}
