package org.twiglau.shop.productsearchweb.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.twiglau.shop.common.feign.MemberClient;
import org.twiglau.shop.common.feign.ProductCategoryClient;
import org.twiglau.shop.common.feign.SKUClient;
import org.twiglau.shop.common.pojo.BaseCatalog1;
import org.twiglau.shop.common.pojo.BaseCatalog2;
import org.twiglau.shop.common.pojo.BaseCatalog3;
import org.twiglau.shop.common.pojo.Member;
import org.twiglau.shop.common.pojo.SkuInfo;
import org.twiglau.shop.common.vo.CatalogNode;
import org.twiglau.shop.common.vo.PageResult;
import org.twiglau.shop.common.vo.ShopSearchQuery;

import java.util.Collections;
import java.util.List;

/**
 * 首页与商品列表页控制器。
 * <p>首页展示真实一级分类和推荐商品；列表页支持按一/二/三级分类下钻与关键词模糊查询。
 * 详情页与加购仍由 shop-product-detail-web / shop-product-cart-web 承担。</p>
 */
@Controller
@RequestMapping("/shop")
public class ShopProductSearchController {

    private static final Logger log = LoggerFactory.getLogger(ShopProductSearchController.class);

    private final ProductCategoryClient productCategoryClient;
    private final SKUClient skuClient;
    private final MemberClient memberClient;

    /** 列表页跳转商品详情页的基地址，来自 application.yml 的 shop.product-detail-base-url */
    @Value("${shop.product-detail-base-url}")
    private String productDetailBaseUrl;

    public ShopProductSearchController(ProductCategoryClient productCategoryClient,
                                       SKUClient skuClient,
                                       MemberClient memberClient) {
        this.productCategoryClient = productCategoryClient;
        this.skuClient = skuClient;
        this.memberClient = memberClient;
    }

    /** 首页：完整三级分类树（hover 展示二/三级）+ 推荐商品 + 顶部会员信息 */
    @GetMapping("/index")
    public String index(@RequestHeader(value = "userId", required = false) String userId, Model model) {
        List<CatalogNode> catalogTree;
        List<SkuInfo> productList;
        try {
            catalogTree = productCategoryClient.getCatalogTree();
            productList = skuClient.findHomeSkuList(12);
        } catch (Exception e) {
            // 商品服务暂不可用时首页降级为空分类/空商品，避免整页 500
            log.warn("查询首页分类或推荐商品失败", e);
            catalogTree = Collections.emptyList();
            productList = Collections.emptyList();
        }
        model.addAttribute("catalogTree", catalogTree);
        model.addAttribute("productList", productList);
        model.addAttribute("member", loadMember(userId));
        return "index";
    }

    /** 列表页：支持 keyword / catalog1Id / catalog2Id / catalog3Id 组合筛选 */
    @GetMapping("/list")
    public String list(@RequestParam(value = "keyword", required = false) String keyword,
                       @RequestParam(value = "catalog1Id", required = false) Integer catalog1Id,
                       @RequestParam(value = "catalog2Id", required = false) Integer catalog2Id,
                       @RequestParam(value = "catalog3Id", required = false) Long catalog3Id,
                       @RequestHeader(value = "userId", required = false) String userId,
                       Model model) {
        List<BaseCatalog1> catalog1List = Collections.emptyList();
        List<BaseCatalog2> catalog2List = Collections.emptyList();
        List<BaseCatalog3> catalog3List = Collections.emptyList();
        List<SkuInfo> productList = Collections.emptyList();

        try {
            catalog1List = productCategoryClient.getCatalog1();
            if (catalog1Id != null) {
                catalog2List = productCategoryClient.getCatalog2WithCat1Id(catalog1Id);
            }
            if (catalog2Id != null) {
                catalog3List = productCategoryClient.getCatalog3WithCat2Id(catalog2Id);
            }
            productList = skuClient.searchSku(keyword, catalog1Id, catalog2Id, catalog3Id);
        } catch (Exception e) {
            log.warn("查询列表页分类或商品失败, keyword={}, catalog1Id={}, catalog2Id={}, catalog3Id={}",
                    keyword, catalog1Id, catalog2Id, catalog3Id, e);
        }

        PageResult<SkuInfo> pageResult = new PageResult<>(
                productList.size(), 1, productList, Collections.emptyList());
        ShopSearchQuery shopSearchQuery = new ShopSearchQuery();
        shopSearchQuery.setKeyword(keyword);
        shopSearchQuery.setCatalog3Id(catalog3Id);

        model.addAttribute("catalog1List", catalog1List);
        model.addAttribute("catalog2List", catalog2List);
        model.addAttribute("catalog3List", catalog3List);
        model.addAttribute("selectedCatalog1Id", catalog1Id);
        model.addAttribute("selectedCatalog2Id", catalog2Id);
        model.addAttribute("selectedCatalog3Id", catalog3Id);
        model.addAttribute("keyword", keyword);
        model.addAttribute("productList", productList);
        model.addAttribute("pageResult", pageResult);
        model.addAttribute("shopSearchQuery", shopSearchQuery);
        // 旧列表模板仍引用属性筛选与面包屑结构；当前未接 ES 聚合，按空列表渲染
        model.addAttribute("attrList", Collections.emptyList());
        model.addAttribute("attrValueSelectedList", Collections.emptyList());
        model.addAttribute("urlParams", "");
        model.addAttribute("member", loadMember(userId));
        model.addAttribute("productDetailBaseUrl", productDetailBaseUrl);
        return "list";
    }

    private Member loadMember(String userId) {
        if (!StringUtils.hasText(userId)) {
            return null;
        }
        try {
            return memberClient.findById(Long.valueOf(userId));
        } catch (Exception e) {
            // 用户不存在或用户服务暂不可用时按未登录态渲染
            log.warn("查询会员信息失败, userId={}", userId, e);
            return null;
        }
    }
}
