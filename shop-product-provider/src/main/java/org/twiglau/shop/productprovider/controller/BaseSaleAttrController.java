package org.twiglau.shop.productprovider.controller;


import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.twiglau.shop.common.pojo.BaseSaleAttr;
import org.twiglau.shop.common.service.IBaseSaleAttrService;

import java.util.List;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class BaseSaleAttrController {
    private final IBaseSaleAttrService  baseSaleAttrService;

    @PostMapping("/baseSaleAttrList")
    public List<BaseSaleAttr> findAllBaseSaleAttr() {
        return  baseSaleAttrService.findAllBaseSaleAttr();
    }
}
