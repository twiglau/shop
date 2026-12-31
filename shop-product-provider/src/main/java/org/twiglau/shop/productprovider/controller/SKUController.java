package org.twiglau.shop.productprovider.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.twiglau.shop.common.exception.LockStockException;
import org.twiglau.shop.common.pojo.Order;
import org.twiglau.shop.common.pojo.SkuInfo;
import org.twiglau.shop.common.service.ISKUService;
import org.twiglau.shop.common.vo.OrderItem;
import org.twiglau.shop.common.vo.ResponseData;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class SKUController {
    private final ISKUService skuService;

    @PostMapping("/saveSkuInfo")
    public void saveSkuInfo(@RequestBody SkuInfo skuInfo) {
        skuService.saveSkuInfo(skuInfo);
    }

    @GetMapping("/{skuInfoId}")
    public SkuInfo findSkuInfo(@PathVariable("skuInfoId") Integer skuInfoId) {
        return skuService.findBySkuInfoId(skuInfoId);
    }

    @GetMapping("/findSkuSaleAttrValuesBySpuId")
    public Map<String, Long> findSkuSaleAttrValuesBySpuId(@RequestParam Long spuId) {
        return skuService.findSkuSaleAttrValuesBySpuId(spuId);
    }

    @GetMapping("/findAll")
    public List<SkuInfo> findAll(@RequestParam Long catalog3Id) {
        return skuService.findAll(catalog3Id);
    }

    /** 首页推荐商品：按 id 升序取前 limit 个 SKU */
    @GetMapping("/homeSkuList")
    public List<SkuInfo> homeSkuList(@RequestParam(value = "limit", defaultValue = "12") Integer limit) {
        return skuService.findHomeSkuList(limit);
    }

    /** 列表页商品查询：关键词与分类筛选条件均可选 */
    @GetMapping("/searchSku")
    public List<SkuInfo> searchSku(@RequestParam(value = "keyword", required = false) String keyword,
                                   @RequestParam(value = "catalog1Id", required = false) Integer catalog1Id,
                                   @RequestParam(value = "catalog2Id", required = false) Integer catalog2Id,
                                   @RequestParam(value = "catalog3Id", required = false) Long catalog3Id) {
        return skuService.searchSku(keyword, catalog1Id, catalog2Id, catalog3Id);
    }

    /**
     * 按销售属性值组合反查 skuId，例如 ?spuId=6&saleAttrValueIds=13,12
     * 属性值顺序不限，服务内部会排序；spuId 可选，传了能缩小查询范围
     */
    @PostMapping("/getSkuIdByValueIds")
    public String getSkuIdByValueIds(@RequestParam(required = false) Long spuId,
                                     @RequestParam List<Long> saleAttrValueIds) {
        return skuService.selectSkuIdByValueIds(spuId, saleAttrValueIds);
    }

    /**
     * 根据 skuId 查询价格
     */
    @GetMapping("/findPriceBySkuId")
    public BigDecimal findPriceBySkuId(@RequestParam("skuId") Long skuId) {
        return skuService.findPriceBySkuId(skuId);
    }

    /**
     * 批量查询 sku 价格：入参为 skuId 列表，返回 skuId -> price 的 Map
     */
    @PostMapping("/findPriceMap")
    public Map<Long, BigDecimal> findPriceMap(@RequestBody List<Long> skuIds) {
        return skuService.findPriceMap(skuIds);
    }

    /**
     * 批量查询每个 sku 是否有可用库存，入参为 skuId 列表
     */
    @PostMapping("/getSkuStock")
    public Map<Long, Boolean> getSkuStock(@RequestBody List<Long> skuIds) {
        return skuService.getSkuStock(skuIds);
    }

    /**
     * 下单时锁定库存，任一 sku 库存不足返回失败信息
     */
    @PostMapping("/orderLockStock")
    public ResponseData<Order> orderLockStock(@RequestBody List<OrderItem> orderItemList) {
        try {
            skuService.orderLockStock(orderItemList);
            return new ResponseData<>(null, 200, "库存锁定成功");
        } catch (LockStockException e) {
            return new ResponseData<>(null, 500, e.getMessage());
        }
    }

    /**
     * 关单/超时未支付时解锁库存，重复调用只会解锁一次（幂等）
     */
    @PostMapping("/orderUnlockStock")
    public ResponseData<Order> orderUnlockStock(@RequestParam("orderId") Long orderId) {
        skuService.orderUnlockStock(orderId);
        return new ResponseData<>(null, 200, "库存解锁成功");
    }
}
