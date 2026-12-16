package org.twiglau.shop.productconsumer.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.twiglau.shop.common.feign.ProductClient;
import org.twiglau.shop.common.pojo.Order;
import org.twiglau.shop.common.pojo.SkuInfo;
import org.twiglau.shop.common.vo.OrderItem;
import org.twiglau.shop.common.vo.ResponseData;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class SKUController {
    private final ProductClient productClient;

    @PostMapping("/saveSkuInfo")
    public void saveSkuInfo(@RequestBody SkuInfo skuInfo) {
        productClient.saveSkuInfo(skuInfo);
    }

    @GetMapping("/{skuInfoId}")
    public SkuInfo findSkuInfo(@PathVariable("skuInfoId") Integer skuInfoId) {
        return productClient.findBySkuInfoId(skuInfoId);
    }

    @GetMapping("/findAll")
    public List<SkuInfo> findAll(@RequestParam("catalog3Id") Long catalog3Id) {
        return productClient.findAll(catalog3Id);
    }

    @GetMapping("/findSkuSaleAttrValuesBySpuId")
    public Map<String, Long> findSkuSaleAttrValuesBySpuId(@RequestParam("spuId") Long spuId) {
        return productClient.findSkuSaleAttrValuesBySpuId(spuId);
    }

    @PostMapping("/getSkuIdByValueIds")
    public String getSkuIdByValueIds(@RequestParam(value = "spuId", required = false) Long spuId,
                                     @RequestParam("saleAttrValueIds") List<Long> saleAttrValueIds) {
        return productClient.getSkuIdByValueIds(spuId, saleAttrValueIds);
    }

    @GetMapping("/findPriceBySkuId")
    public BigDecimal findPriceBySkuId(@RequestParam("skuId") Long skuId) {
        return productClient.findPriceBySkuId(skuId);
    }

    @PostMapping("/getSkuStock")
    public Map<Long, Boolean> getSkuStock(@RequestBody List<Long> skuIds) {
        return productClient.getSkuStock(skuIds);
    }

    @PostMapping("/orderLockStock")
    public ResponseData<Order> orderLockStock(@RequestBody List<OrderItem> orderItemList) {
        return productClient.orderLockStock(orderItemList);
    }

    @PostMapping("/orderUnlockStock")
    public ResponseData<Order> orderUnlockStock(@RequestParam("orderId") Long orderId) {
        return productClient.orderUnlockStock(orderId);
    }
}
