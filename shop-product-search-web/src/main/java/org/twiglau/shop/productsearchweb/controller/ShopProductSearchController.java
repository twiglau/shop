package org.twiglau.shop.productsearchweb.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.twiglau.shop.common.feign.ProductClient;
import org.twiglau.shop.common.feign.ShopSearchClient;
import org.twiglau.shop.common.pojo.BaseAttrInfo;
import org.twiglau.shop.common.pojo.BaseAttrValue;
import org.twiglau.shop.common.pojo.SearchSkuInfo;
import org.twiglau.shop.common.vo.PageResult;
import org.twiglau.shop.common.vo.ShopSearchCrumbs;
import org.twiglau.shop.common.vo.ShopSearchQuery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/shop")
@RequiredArgsConstructor
public class ShopProductSearchController {

    private final ShopSearchClient shopSearchClient;
    private final ProductClient productClient;

    /** 列表页跳转商品详情页的基地址，来自 application.yml 的 shop.product-detail-base-url */
    @Value("${shop.product-detail-base-url}")
    private String productDetailBaseUrl;

    @GetMapping("/index")
    public String index() {
        return "index";
    }

    @GetMapping("/list")
    public String list(ShopSearchQuery shopSearchQuery, Model model) {
        // 1. 根据页面参数查询 ES
        PageResult<SearchSkuInfo> pageResult = shopSearchClient.searchByParams(shopSearchQuery);

        // 2. 将 pageResult 和 shopSearchQuery 放入 model 域
        model.addAttribute("pageResult", pageResult);
        model.addAttribute("shopSearchQuery", shopSearchQuery);
        // 供模板拼接详情页链接，避免在模板里写死 host:port
        model.addAttribute("productDetailBaseUrl", productDetailBaseUrl);

        // 3. 根据聚合得到的 valueIds 查询所有属性名和属性值
        List<Integer> valueIds = pageResult == null || CollectionUtils.isEmpty(pageResult.getValueIds())
                ? Collections.emptyList()
                : pageResult.getValueIds();
        List<BaseAttrInfo> baseAttrInfoList = valueIds.isEmpty()
                ? new ArrayList<>()
                : new ArrayList<>(productClient.getAttrByValueIds(valueIds));

        List<String> deleteValueIds = shopSearchQuery.getValueIds();
        if (!CollectionUtils.isEmpty(deleteValueIds)) {
            // 构造面包屑导航
            List<ShopSearchCrumbs> crumbsList = new ArrayList<>();
            for (String deleteValueId : deleteValueIds) {
                BaseAttrInfo matchedAttrInfo = baseAttrInfoList.stream()
                        .filter(attrInfo -> attrInfo.getAttrValueList() != null && attrInfo.getAttrValueList().stream()
                                .anyMatch(attrValue -> String.valueOf(attrValue.getId()).equals(deleteValueId)))
                        .findFirst()
                        .orElse(null);
                if (matchedAttrInfo == null) {
                    continue;
                }
                BaseAttrValue matchedAttrValue = matchedAttrInfo.getAttrValueList().stream()
                        .filter(attrValue -> String.valueOf(attrValue.getId()).equals(deleteValueId))
                        .findFirst()
                        .orElse(null);
                if (matchedAttrValue == null) {
                    continue;
                }

                ShopSearchCrumbs shopSearchCrumbs = new ShopSearchCrumbs();
                shopSearchCrumbs.setAttrName(matchedAttrInfo.getAttrName());
                shopSearchCrumbs.setValueName(matchedAttrValue.getValueName());
                shopSearchCrumbs.setUrlParams(getUrlParams(shopSearchQuery, deleteValueId));
                crumbsList.add(shopSearchCrumbs);
            }
            model.addAttribute("attrValueSelectedList", crumbsList);

            // 删除用户已选属性值所在的整个属性组
            baseAttrInfoList.removeIf(attrInfo -> attrInfo.getAttrValueList() != null &&
                    attrInfo.getAttrValueList().stream()
                            .anyMatch(attrValue -> deleteValueIds.contains(String.valueOf(attrValue.getId()))));
        }
        model.addAttribute("attrList", baseAttrInfoList);

        // 4. 拼接当前搜索条件，供页面链接和分页使用
        model.addAttribute("urlParams", getUrlParams(shopSearchQuery));

        return "list";
    }

    /**
     * 从 shopSearchQuery 取出参数拼成 query string；传 deleteValueIds 时去掉自身 valueId（面包屑用）。
     */
    private String getUrlParams(ShopSearchQuery shopSearchQuery, String... deleteValueIds) {
        String keyword = shopSearchQuery.getKeyword();
        Long catalog3Id = shopSearchQuery.getCatalog3Id();
        List<String> valueIds = shopSearchQuery.getValueIds();

        StringBuilder urlParams = new StringBuilder();

        if (StringUtils.hasText(keyword)) {
            urlParams.append("keyword=").append(keyword);
        }

        if (catalog3Id != null) {
            if (urlParams.length() != 0) {
                urlParams.append("&");
            }
            urlParams.append("catalog3Id=").append(catalog3Id);
        }

        if (!CollectionUtils.isEmpty(valueIds)) {
            if (urlParams.length() != 0) {
                urlParams.append("&");
            }
            if (deleteValueIds.length == 0) {
                urlParams.append(valueIds.stream()
                        .map(valueId -> "valueIds=" + valueId)
                        .collect(Collectors.joining("&")));
            } else {
                String valueIdStr = valueIds.stream()
                        .filter(valueId -> !valueId.equals(deleteValueIds[0]))
                        .map(valueId -> "valueIds=" + valueId)
                        .collect(Collectors.joining("&"));
                int lastIndex = urlParams.lastIndexOf("&");
                if (!StringUtils.hasText(valueIdStr) && lastIndex != -1) {
                    urlParams.deleteCharAt(lastIndex);
                } else if (StringUtils.hasText(valueIdStr)) {
                    urlParams.append(valueIdStr);
                }
            }
        }

        return urlParams.toString();
    }
}
