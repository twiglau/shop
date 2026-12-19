package org.twiglau.shop.searchprovider.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.twiglau.shop.common.pojo.SearchSkuInfo;
import org.twiglau.shop.common.service.ISearchSkuInfoService;
import org.twiglau.shop.common.vo.PageResult;
import org.twiglau.shop.common.vo.ShopSearchQuery;

import javax.validation.Valid;

/**
 * 搜索接口 —— shop-a 写法保持一致：
 *   GET 查询条件用 POJO 隐式绑定（无注解），@Valid 触发 ShopSearchQuery 的 Bean Validation。
 *   错误示例：@RequestParam ShopSearchQuery（把 POJO 当单个参数名找，会 400）。
 */
@Validated
@RestController
@RequestMapping("shop/product")
@RequiredArgsConstructor
public class SearchSkuInfoController {
    private final ISearchSkuInfoService searchSkuInfoService;

    /**
     * URL 示例：
     *   GET /shop/product/searchByParams?keyword=iPhone&catalog3Id=486&valueIds=252&valueIds=247&currentPage=1&pageSize=8
     * Spring MVC 自动按字段名绑定到 ShopSearchQuery（隐式 @ModelAttribute），
     * @Valid 触发校验：currentPage < 1 或 pageSize > 100 会抛 ConstraintViolationException。
     */
    @GetMapping("/searchByParams")
    public PageResult<SearchSkuInfo> searchByParams(@Valid ShopSearchQuery searchQuery) {
        return searchSkuInfoService.searchByParams(searchQuery);
    }
}
