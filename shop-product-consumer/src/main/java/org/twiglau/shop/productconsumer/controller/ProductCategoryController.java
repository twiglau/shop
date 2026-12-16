package org.twiglau.shop.productconsumer.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.twiglau.shop.common.feign.ProductClient;
import org.twiglau.shop.common.pojo.BaseCatalog1;
import org.twiglau.shop.common.pojo.BaseCatalog2;
import org.twiglau.shop.common.pojo.BaseCatalog3;

import java.util.List;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class ProductCategoryController {
    private  final ProductClient productClient;

    @PostMapping("/getCatalog1")
    public List<BaseCatalog1>  getCatalog1() {
        return productClient.getCatalog1();
    }

    @PostMapping("/getCatalog2")
    public List<BaseCatalog2> getCatalog2(@RequestParam Integer catalog1Id) {
        return productClient.getCatalog2WithCat1Id(catalog1Id);
    }

    @PostMapping("/getCatalog3")
    public List<BaseCatalog3> getCatalog3(@RequestParam Integer catalog2Id) {
        return productClient.getCatalog3WithCat2Id(catalog2Id);
    }
}
