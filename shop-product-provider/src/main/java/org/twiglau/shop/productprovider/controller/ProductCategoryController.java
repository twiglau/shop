package org.twiglau.shop.productprovider.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.twiglau.shop.common.pojo.BaseCatalog1;
import org.twiglau.shop.common.pojo.BaseCatalog2;
import org.twiglau.shop.common.pojo.BaseCatalog3;
import org.twiglau.shop.common.service.IProductCategoryService;
import org.twiglau.shop.common.vo.CatalogNode;

import java.util.List;

@RestController
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class ProductCategoryController {
    private final IProductCategoryService productCategoryService;

    @PostMapping("/getCatalog1")
    public List<BaseCatalog1> getCatalog1() {
        return productCategoryService.findAll();
    }

    @PostMapping("/getCatalog2WithCat1Id")
    public List<BaseCatalog2> getCatalog2WithCat1Id(@RequestParam Integer catalog1Id) {
        return productCategoryService.findByCatalog1Id(catalog1Id);
    }

    @PostMapping("/getCatalog3WithCat2Id")
    public List<BaseCatalog3> getCatalog3WithCat2Id(@RequestParam Integer catalog2Id) {
        return productCategoryService.findByCatalog2Id(catalog2Id);
    }

    /** 完整三级分类树，供首页分类 hover 面板一次性渲染 */
    @GetMapping("/catalogTree")
    public List<CatalogNode> catalogTree() {
        return productCategoryService.buildCatalogTree();
    }
}
