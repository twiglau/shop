package org.twiglau.shop.common.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.twiglau.shop.common.pojo.Order;
import org.twiglau.shop.common.pojo.SkuInfo;
import org.twiglau.shop.common.vo.OrderItem;
import org.twiglau.shop.common.vo.ResponseData;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 商品服务（SKU 相关）Feign 客户端。
 * <p>接口定义与 shop-product-provider 的工程里的 SKUController 一一对应，改任一边都要同步。</p>
 * <p>同一个服务名有多个客户端接口时，必须用 contextId 区分，否则 FeignClientSpecification 会重名冲突。</p>
 */
@FeignClient(name = "shop-product-provider", contextId = "skuClient")
public interface SKUClient {

    @PostMapping("/shop/product/saveSkuInfo")
    void saveSkuInfo(@RequestBody SkuInfo skuInfo);

    @GetMapping("/shop/product/{skuInfoId}")
    SkuInfo findBySkuInfoId(@PathVariable("skuInfoId") Integer skuInfoId);

    @GetMapping("/shop/product/findAll")
    List<SkuInfo> findAll(@RequestParam("catalog3Id") Long catalog3Id);

    /** 首页推荐商品：按 id 升序取前 limit 个 SKU */
    @GetMapping("/shop/product/homeSkuList")
    List<SkuInfo> findHomeSkuList(@RequestParam("limit") Integer limit);

    /** 列表页商品查询：关键词与分类筛选条件均可选 */
    @GetMapping("/shop/product/searchSku")
    List<SkuInfo> searchSku(@RequestParam(value = "keyword", required = false) String keyword,
                            @RequestParam(value = "catalog1Id", required = false) Integer catalog1Id,
                            @RequestParam(value = "catalog2Id", required = false) Integer catalog2Id,
                            @RequestParam(value = "catalog3Id", required = false) Long catalog3Id);

    @GetMapping("/shop/product/findSkuSaleAttrValuesBySpuId")
    Map<String, Long> findSkuSaleAttrValuesBySpuId(@RequestParam("spuId") Long spuId);

    /**
     * 按销售属性值组合反查 skuId，属性值顺序不限（服务端会排序去重）
     */
    @PostMapping("/shop/product/getSkuIdByValueIds")
    String getSkuIdByValueIds(@RequestParam(value = "spuId", required = false) Long spuId,
                              @RequestParam("saleAttrValueIds") List<Long> saleAttrValueIds);

    /**
     * 根据 skuId 查询价格
     */
    @GetMapping("/shop/product/findPriceBySkuId")
    BigDecimal findPriceBySkuId(@RequestParam("skuId") Long skuId);

    /**
     * 批量查询 sku 价格，返回 skuId -> price；不存在或无价格的 sku 不在 Map 中
     */
    @PostMapping("/shop/product/findPriceMap")
    Map<Long, BigDecimal> findPriceMap(@RequestBody List<Long> skuIds);

    /**
     * 批量查询每个 sku 是否有可用库存
     */
    @PostMapping("/shop/product/getSkuStock")
    Map<Long, Boolean> getSkuStock(@RequestBody List<Long> skuIds);

    /**
     * 下单锁定库存，返回 code=200 表示成功，500 表示库存不足
     */
    @PostMapping("/shop/product/orderLockStock")
    ResponseData<Order> orderLockStock(@RequestBody List<OrderItem> orderItemList);

    /**
     * 关单/超时未支付时解锁库存，重复调用只会解锁一次（幂等）
     */
    @PostMapping("/shop/product/orderUnlockStock")
    ResponseData<Order> orderUnlockStock(@RequestParam("orderId") Long orderId);
}
