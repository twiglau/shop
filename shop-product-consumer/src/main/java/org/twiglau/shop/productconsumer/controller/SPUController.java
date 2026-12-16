package org.twiglau.shop.productconsumer.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.twiglau.shop.common.feign.ProductClient;
import org.twiglau.shop.common.pojo.ProductImage;
import org.twiglau.shop.common.pojo.ProductInfo;
import org.twiglau.shop.common.pojo.ProductSaleAttr;

import java.util.List;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class SPUController {
    private final ProductClient productClient;

    /*获取spu列表：通过 Feign 调用 product-provider 的 /shop/product/productInfoList*/
    @GetMapping("/spuList")
    public List<ProductInfo> productInfoList(@RequestParam Integer catalog3Id) {
        return productClient.productInfoList(catalog3Id);
    }

    @PostMapping("/fileUpload")
    public String fileUpload(@RequestParam("file") MultipartFile file) {
        return productClient.fileUpload(file);
    }

    /*新增/修改 SPU：转交 product-provider 落库，图片和销售属性一并提交*/
    @PostMapping("/saveSpuInfo")
    public void saveProductInfo(@RequestBody ProductInfo productInfo) {
        productClient.saveProductInfo(productInfo);
    }

    @GetMapping("/spuImageList")
    public List<ProductImage> spuImageList(@RequestParam Integer spuId) {
        return productClient.spuImageList(spuId);
    }

    @GetMapping("/productSaleAttrsAndCheck")
    public List<ProductSaleAttr> productSaleAttrsAndCheck(
            @RequestParam Integer spuId,
            @RequestParam Integer skuId) {
        return productClient.productSaleAttrsAndCheck(spuId, skuId);
    }

    @GetMapping("/findSPUBySkuId")
    public ProductInfo findSPUBySkuId(@RequestParam Long skuId) {
        return productClient.findSPUBySkuId(skuId);
    }
}
