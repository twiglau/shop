package org.twiglau.shop.productconsumer.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.twiglau.shop.common.feign.ProductClient;
import org.twiglau.shop.common.pojo.BaseSaleAttr;

import java.util.List;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class BaseSaleAttrController {
    private final ProductClient productClient;

    @PostMapping("/baseSaleAttrList")
    public List<BaseSaleAttr> findAllBaseSaleAttr() {
        return productClient.findAllBaseSaleAttr();
    }
}
