package org.twiglau.shop.common.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.twiglau.shop.common.pojo.BaseSaleAttr;
import org.twiglau.shop.common.pojo.ProductImage;
import org.twiglau.shop.common.pojo.ProductInfo;
import org.twiglau.shop.common.pojo.ProductSaleAttr;

import java.util.List;

/**
 * 商品服务（SPU 相关）Feign 客户端。
 * <p>接口定义与 shop-product-provider 工程里的 SPUController 一一对应，改任一边都要同步。</p>
 * <p>同一个服务名有多个客户端接口时，必须用 contextId 区分，否则 FeignClientSpecification 会重名冲突。</p>
 */
@FeignClient(name = "shop-product-provider", contextId = "spuClient")
public interface SPUClient {

    @GetMapping("/shop/product/productInfoList")
    List<ProductInfo> productInfoList(@RequestParam("catalog3Id") Integer catalog3Id);

    /**
     * 新增或修改 SPU（图片、销售属性随 SPU 一起提交）
     */
    @PostMapping("/shop/product/saveSpuInfo")
    void saveProductInfo(@RequestBody ProductInfo productInfo);

    /**
     * 文件上传，multipart/form-data
     */
    @PostMapping(value = "/shop/product/fileUpload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    String fileUpload(@RequestPart("file") MultipartFile file);

    @PostMapping("/shop/product/spuImageList")
    List<ProductImage> spuImageList(@RequestParam("spuId") Integer spuId);

    @PostMapping("/shop/product/spuSaleAttrList")
    List<ProductSaleAttr> spuSaleAttrList(@RequestParam("spuId") Integer spuId);

    @GetMapping("/shop/product/productSaleAttrsAndCheck")
    List<ProductSaleAttr> productSaleAttrsAndCheck(@RequestParam("spuId") Integer spuId,
                                                   @RequestParam("skuId") Integer skuId);

    @GetMapping("/shop/product/findSPUBySkuId")
    ProductInfo findSPUBySkuId(@RequestParam("skuId") Long skuId);
}
