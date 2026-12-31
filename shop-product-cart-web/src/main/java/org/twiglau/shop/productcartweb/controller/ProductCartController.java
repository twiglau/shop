package org.twiglau.shop.productcartweb.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.twiglau.shop.common.service.IProductCartService;
import org.twiglau.shop.common.vo.Cart;
import org.twiglau.shop.common.vo.CartItem;
import org.twiglau.shop.common.vo.UserInfo;

import javax.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 购物车页面与交互接口。
 * <p>身份由 CartInterceptor 放入 request 域的 userInfo 提供；
 * 跨模块跳转统一使用配置的网关基地址 baseUrl，不硬编码端口。</p>
 */
@Controller
@RequestMapping("/shop/cart")
public class ProductCartController {

    private static final Logger log = LoggerFactory.getLogger(ProductCartController.class);

    private final IProductCartService productCartService;

    @Value("${shop.web.base-url}")
    private String baseUrl;

    public ProductCartController(IProductCartService productCartService) {
        this.productCartService = productCartService;
    }

    /** 加入购物车：成功后走 PRG 重定向到成功页，避免刷新重复提交 */
    @PostMapping("/addToCart")
    public String addToCart(HttpServletRequest request, Long skuId, Integer num) {
        UserInfo userInfo = userInfo(request);
        try {
            productCartService.addToCart(userInfo, skuId, num);
        } catch (IllegalArgumentException e) {
            log.warn("加购失败: {}", e.getMessage());
            return "redirect:/shop/cart/index";
        }
        // PRG：POST 只负责写购物车，成功页用 GET 展示，刷新不会重复加购
        return "redirect:/shop/cart/addSuccess?skuId=" + skuId;
    }

    /** 加购成功页（PRG 落地页）：从购物车读取该 sku 的最新数量，幂等展示 */
    @GetMapping("/addSuccess")
    public String addSuccess(@RequestParam(value = "skuId", required = false) Long skuId,
                             HttpServletRequest request, Model model) {
        UserInfo userInfo = userInfo(request);
        Cart cart = productCartService.getUserCart(userInfo);
        CartItem cartItem = cart.getCartItems() == null ? null : cart.getCartItems().stream()
                .filter(item -> skuId != null && skuId.equals(item.getSkuId()))
                .findFirst()
                .orElse(null);
        model.addAttribute("cartItem", cartItem);
        model.addAttribute("userInfo", userInfo);
        model.addAttribute("baseUrl", baseUrl);
        return "success";
    }

    /** 购物车首页：登录用户此时会先把临时车合并进来 */
    @GetMapping("/index")
    public String index(HttpServletRequest request, Model model) {
        UserInfo userInfo = userInfo(request);
        Cart cart = productCartService.getUserCart(userInfo);
        model.addAttribute("cart", cart);
        model.addAttribute("userInfo", userInfo);
        model.addAttribute("baseUrl", baseUrl);
        model.addAttribute("returnURL", baseUrl + "/shop/cart/index");
        return "index";
    }

    /** 勾选 / 取消勾选：有副作用，使用 POST 并走 PRG 回购物车页 */
    @PostMapping("/checkCartItem")
    public String checkCartItem(HttpServletRequest request, Long skuId, Integer check) {
        productCartService.checkCartItem(userInfo(request), skuId, check);
        return "redirect:" + baseUrl + "/shop/cart/index";
    }

    /** 修改数量（非 AJAX 回退入口）：有副作用，使用 POST */
    @PostMapping("/changeNumber")
    public String changeNumber(HttpServletRequest request, Long skuId, Integer number) {
        productCartService.changeCartItemNumber(userInfo(request), skuId, number);
        return "redirect:" + baseUrl + "/shop/cart/index";
    }

    /** 删除购物项：有副作用，使用 POST */
    @PostMapping("/deleteCartItem")
    public String deleteCartItem(HttpServletRequest request, Long skuId) {
        productCartService.deleteCartItemBySkuId(userInfo(request), skuId);
        return "redirect:" + baseUrl + "/shop/cart/index";
    }

    /** 数量步进器 AJAX 更新：返回服务端最新数量、小计与整车汇总，避免整页刷新 */
    @PostMapping("/changeNumberAjax")
    @ResponseBody
    public Map<String, Object> changeNumberAjax(HttpServletRequest request, Long skuId, Integer number) {
        UserInfo userInfo = userInfo(request);
        productCartService.changeCartItemNumber(userInfo, skuId, number);
        Cart cart = productCartService.getUserCart(userInfo);
        CartItem changed = cart.getCartItems() == null ? null : cart.getCartItems().stream()
                .filter(item -> skuId != null && skuId.equals(item.getSkuId()))
                .findFirst()
                .orElse(null);
        Map<String, Object> data = new HashMap<>();
        data.put("skuId", skuId);
        data.put("number", changed == null ? 0 : changed.getNumber());
        data.put("subtotal", changed == null ? BigDecimal.ZERO : changed.getSubtotal());
        data.put("totalNumber", cart.getTotalNumber());
        data.put("totalPrice", cart.getTotalPrice());
        return data;
    }

    /** 供订单模块通过 Feign 调用：获取已勾选购物项并刷新实时价；降级响应由 CartDegradationHandler 统一处理 */
    @PostMapping("/getCheckedCartItems")
    @ResponseBody
    public List<CartItem> getCheckedCartItems(@RequestBody UserInfo userInfo) {
        return productCartService.getCheckedCartItems(userInfo);
    }

    private UserInfo userInfo(HttpServletRequest request) {
        return (UserInfo) request.getAttribute("userInfo");
    }
}
