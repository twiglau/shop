package org.twiglau.shop.productprovider.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.twiglau.shop.common.pojo.BaseAttrInfo;
import org.twiglau.shop.common.pojo.BaseAttrValue;
import org.twiglau.shop.common.service.IProductAttrInfoService;

import java.util.List;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class ProductAttrInfoController {
    private final IProductAttrInfoService productAttrInfoService;

    @GetMapping("/attrInfoListWithCatalog3Id")
    public List<BaseAttrInfo> getAttrByCatalog3Id(@RequestParam("catalog3Id") Integer catalog3Id){
        return productAttrInfoService.getAttrByCatalog3Id(catalog3Id);
    }

    @PostMapping("/saveAttrInfo")
    public String saveAttrInfo(@RequestBody BaseAttrInfo baseAttrInfo){
        productAttrInfoService.saveAttrInfo(baseAttrInfo);
        return "success";
    }

    @PostMapping("/getAttrValueListWithAttrId")
    public List<BaseAttrValue> getAttrValueList(@RequestParam("attrId") Integer attrId){
        return productAttrInfoService.getAttrValueByAttrId(attrId);
    }

    @PostMapping("/getAttrByValueIds")
    public List<BaseAttrInfo> getAttrByValueIds(@RequestBody List<Integer> attrIds){
        return productAttrInfoService.findByValueIds(attrIds);
    }
}
