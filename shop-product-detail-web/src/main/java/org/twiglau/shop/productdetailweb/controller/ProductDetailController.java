package org.twiglau.shop.productdetailweb.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.twiglau.shop.common.feign.SKUClient;
import org.twiglau.shop.common.feign.SPUClient;
import org.twiglau.shop.common.pojo.ProductSaleAttr;
import org.twiglau.shop.common.pojo.SkuInfo;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 商品详情页控制器。
 *
 * <p>对应 shop-a 的 ProductDetailController，注入 shop 的拆分客户端：
 * <ul>
 *   <li>{@link SKUClient}：查询 SKU 详情、按销售属性值反查 SKU</li>
 *   <li>{@link SPUClient}：查询 SPU 的销售属性及选中态</li>
 * </ul>
 * <p>注意：ProductClient 同时继承了 SKUClient 和 SPUClient，
 * 若它也被注册为 Feign Bean，按类型注入会出现多个候选 Bean。
 * 所以启动类用 @EnableFeignClients(clients = {SKUClient.class, SPUClient.class})
 * 只注册这两个客户端，控制器这里直接按类型注入即可，不需要 @Qualifier。</p>
 */
@Controller
@RequestMapping("/shop/product")
@RequiredArgsConstructor
public class ProductDetailController {

    private final SKUClient skuClient;
    private final SPUClient spuClient;

    /** 页面跨模块跳转基地址（登录/购物车等），来自 application.yml 的 shop.web.base-url */
    @Value("${shop.web.base-url}")
    private String baseUrl;

    /**
     * 商品详情页：GET /shop/product/{skuInfoId}.html
     */
    @GetMapping("/{skuInfoId}.html")
    public String detail(@PathVariable Integer skuInfoId,
                         @RequestHeader(value = "username", required = false) String username,
                         Model model) {
        // 1. 查询当前 SKU 信息（含 skuImageList、skuSaleAttrValueList）
        SkuInfo skuInfo = skuClient.findBySkuInfoId(skuInfoId);
        model.addAttribute("skuInfo", skuInfo);

        // 2. 根据 SPU 查询销售属性及当前 SKU 的选中态
        if (skuInfo != null && skuInfo.getProductId() != null) {
            List<ProductSaleAttr> productSaleAttrList = spuClient.productSaleAttrsAndCheck(
                    skuInfo.getProductId().intValue(), skuInfoId);
            model.addAttribute("productSaleAttrList", productSaleAttrList);

            // 2.1 当前 SPU 下「属性值组合(升序 # 拼接) -> skuId」的真实映射，供页面本地查表切换 SKU。
            //     不用静态 js 缓存（旧库 id 会不一致），也不必每点一次都发 AJAX 反查。
            Map<String, Long> skuIdMap = skuClient.findSkuSaleAttrValuesBySpuId(skuInfo.getProductId());
            model.addAttribute("skuIdMap", skuIdMap == null ? Collections.emptyMap() : skuIdMap);
        }

        // 3. 登录态/回跳地址：username 由网关校验 token 后注入请求头（未登录时为空）；
        //    baseUrl 供模板拼接跨模块链接（登录/购物车），来自配置而不是写死在模板里
        model.addAttribute("username", username == null ? "" : username);
        model.addAttribute("baseUrl", baseUrl);
        model.addAttribute("returnURL", baseUrl + "/shop/product/" + skuInfoId + ".html");
        return "productDetail";
    }

    /**
     * 切换销售属性时反查 SKU：POST /shop/product/getSkuIdByValueIds
     *
     * <p>页面 JS 提交的 valueIds 形如 "284#287"（多个属性值 id 用 # 拼接），
     * 需转成 List&lt;Long&gt; 再调用 SKUClient（shop 的 Feign 参数是 List）。</p>
     */
    @PostMapping("/getSkuIdByValueIds")
    @ResponseBody
    public String getSkuIdByValueIds(String valueIds) {
        if (!StringUtils.hasText(valueIds)) {
            return null;
        }
        List<Long> saleAttrValueIds = Arrays.stream(valueIds.split("#"))
                .filter(StringUtils::hasText)
                .map(Long::valueOf)
                .collect(Collectors.toList());
        if (saleAttrValueIds.isEmpty()) {
            return null;
        }
        // spuId 可不传（null），服务端会按属性值组合反查 skuId
        return skuClient.getSkuIdByValueIds(null, saleAttrValueIds);
    }
}
