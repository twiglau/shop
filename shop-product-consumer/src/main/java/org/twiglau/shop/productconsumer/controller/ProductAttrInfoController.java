package org.twiglau.shop.productconsumer.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.twiglau.shop.common.feign.ProductClient;
import org.twiglau.shop.common.pojo.BaseAttrInfo;
import org.twiglau.shop.common.pojo.BaseAttrValue;

import java.util.List;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class ProductAttrInfoController {
    private final ProductClient productClient;

//    根据catalog3Id获取商品对应的基本属性
    @GetMapping("/attrInfoList")
    public List<BaseAttrInfo> getAttrByCatalog3Id(@RequestParam Integer catalog3Id) {
        return productClient.getAttrByCatalog3Id(catalog3Id);
    }

    @PostMapping("/saveAttrInfo")
    public String saveAttrInfo(@RequestBody BaseAttrInfo attrInfo) {
         productClient.saveAttrInfo(attrInfo);
         return "success";
    }

//    根据attrId获取对应的属性值列表
    @PostMapping("/getAttrValueList")
    public List<BaseAttrValue> getAttrValueList(@RequestParam Integer attrId) {
        return productClient.getAttrValueList(attrId);
    }
}
