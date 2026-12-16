package org.twiglau.shop.productprovider.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.twiglau.shop.common.pojo.ProductImage;
import org.twiglau.shop.common.pojo.ProductInfo;
import org.twiglau.shop.common.pojo.ProductSaleAttr;
import org.twiglau.shop.common.service.ISPUService;

import java.util.List;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class SPUController {
    // 必须加 final，否则 @RequiredArgsConstructor 不会把它纳入构造器，运行时为 null
    private final ISPUService spuService;

    @GetMapping("/productInfoList")
    public List<ProductInfo> productInfoList(@RequestParam Integer catalog3Id) {
        return spuService.findAll(catalog3Id);
    }

    @PostMapping("/saveSpuInfo")
    public void saveSpuInfo(@RequestBody ProductInfo productInfo) {
        spuService.saveProductInfo(productInfo);
    }

    @PostMapping("/fileUpload")
    public String fileUpload(@RequestParam("file") MultipartFile file) {
        // TODO
        return "";
    }

    @PostMapping("/spuImageList")
    public List<ProductImage> spuImageList(@RequestParam("spuId") Integer spuId) {
        return spuService.findImagesByPid(spuId);
    }

    @PostMapping("/spuSaleAttrList")
    public List<ProductSaleAttr> spuSaleAttrList(@RequestParam Integer spuId) {
        return spuService.findSaleAttrByPid(spuId);
    }

    @GetMapping("/productSaleAttrsAndCheck")
    public List<ProductSaleAttr> productSaleAttrsAndCheck(
            @RequestParam(value = "spuId", required = false) Integer spuId,
            @RequestParam(value = "skuId", required = false) Integer skuId) {
        return spuService.findSPUSaleAttrAndCheck(spuId, skuId);
    }

    @GetMapping("/findSPUBySkuId")
    public ProductInfo findSPUBySkuId(@RequestParam(value = "skuId", required = false) Long skuId) {
        return spuService.findSPUBySkuId(skuId);
    }

}
