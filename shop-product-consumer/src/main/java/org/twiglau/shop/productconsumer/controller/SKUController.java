package org.twiglau.shop.productconsumer.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.twiglau.shop.common.feign.ProductClient;
import org.twiglau.shop.common.pojo.SkuInfo;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class SKUController {
    private final ProductClient productClient;

    @PostMapping("/saveSkuInfo")
    public void saveSkuInfo(@RequestBody SkuInfo skuInfo) {
        productClient.saveSkuInfo(skuInfo);
    }
}
