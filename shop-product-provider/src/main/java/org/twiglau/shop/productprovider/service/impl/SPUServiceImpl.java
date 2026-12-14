package org.twiglau.shop.productprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.twiglau.shop.common.mapper.*;
import org.twiglau.shop.common.mapper.custom.ProductSaleAttrCustomMapper;
import org.twiglau.shop.common.pojo.*;
import org.twiglau.shop.common.service.ISPUService;

import java.util.Collections;
import java.util.List;


@Service
@RequiredArgsConstructor
public class SPUServiceImpl implements ISPUService {

    private final ProductInfoMapper productInfoMapper;
    private final ProductImageMapper productImageMapper;
    private final ProductSaleAttrMapper productSaleAttrMapper;
    private final ProductSaleAttrValueMapper productSaleAttrValueMapper;
    private final ProductSaleAttrCustomMapper productSaleAttrCustomMapper;
    private final SkuInfoMapper skuInfoMapper;
    private final BrandMapper brandMapper;

    @Override
    public List<ProductInfo> findAll(Integer catalog3Id) {
        ProductInfoExample infoExample = new ProductInfoExample();
        infoExample.createCriteria().andCatalog3IdEqualTo(catalog3Id.longValue());

        return productInfoMapper.selectByExample(infoExample);
    }

    @Override
    public void saveProductInfo(ProductInfo productInfo) {
        //TODO

    }

    @Override
    public List<ProductImage> findImagesByPid(Integer spuId) {
        ProductImageExample example = new ProductImageExample();
        example.createCriteria().andProductIdEqualTo(spuId.longValue());

        return productImageMapper.selectByExample(example);
    }

    @Override
    public List<ProductSaleAttr> findSaleAttrByPid(Integer spuId) {
        // TODO
        return Collections.emptyList();
    }

    @Override
    public List<ProductSaleAttr> findSPUSaleAttrAndCheck(Integer spuId, Integer skuId) {
        return productSaleAttrCustomMapper.selectSPUSaleAttrAndCheck(spuId, skuId);
    }

    @Override
    public ProductInfo findSPUBySkuId(Long skuId) {
        SkuInfo skuInfo = skuInfoMapper.selectByPrimaryKey(skuId);
        ProductInfo productInfo = productInfoMapper.selectByPrimaryKey(skuInfo.getProductId());
        if (productInfo.getTmId() != null) {
            Brand brand = brandMapper.selectByPrimaryKey(productInfo.getTmId());
            productInfo.setBrand(brand);
        }
        return productInfo;
    }
}
