package org.twiglau.shop.productprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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

    /** 图片服务器前缀，为空时不拼接（便于前端直接回传完整 URL） */
    @Value("${shop.image.url-prefix:}")
    private String imageUrlPrefix;

    @Override
    public List<ProductInfo> findAll(Integer catalog3Id) {
        if (catalog3Id == null) {
            return Collections.emptyList();
        }
        ProductInfoExample infoExample = new ProductInfoExample();
        infoExample.createCriteria().andCatalog3IdEqualTo(catalog3Id.longValue());

        return productInfoMapper.selectByExample(infoExample);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveProductInfo(ProductInfo productInfo) {
        if (productInfo == null) {
            throw new IllegalArgumentException("SPU 信息不能为空");
        }

        // 先保存 SPU 主记录，insertSelective 会把自增主键回写到 productInfo.id
        if (productInfo.getId() == null) {
            productInfoMapper.insertSelective(productInfo);
        } else {
            productInfoMapper.updateByPrimaryKeySelective(productInfo);
        }
        Long spuId = productInfo.getId();

        // 图片：有 id 走更新，无 id 走新增，并统一挂到当前 SPU 下
        if (productInfo.getProductImageList() != null) {
            for (ProductImage image : productInfo.getProductImageList()) {
                if (image == null) {
                    continue;
                }
                image.setProductId(spuId);
                // 只有相对路径才拼图片服务器前缀；已是绝对 URL 或已带前缀的不再重复拼接
                String imgUrl = image.getImgUrl();
                if (imgUrl != null && !imgUrl.isEmpty()
                        && !imgUrl.startsWith("http://") && !imgUrl.startsWith("https://")
                        && !imgUrl.startsWith("//")) {
                    String prefix = imageUrlPrefix == null ? "" : imageUrlPrefix.trim();
                    if (!prefix.isEmpty() && !imgUrl.startsWith(prefix)) {
                        if (!prefix.endsWith("/")) {
                            prefix = prefix + "/";
                        }
                        image.setImgUrl(prefix + imgUrl);
                    }
                }

                if (image.getId() == null) {
                    productImageMapper.insertSelective(image);
                } else {
                    productImageMapper.updateByPrimaryKeySelective(image);
                }
            }
        }

        // 销售属性及其属性值：属性值继承所属销售属性的 saleAttrId
        // 这是方法最后一段，list 为空可直接 return；循环内只能用 continue
        if (productInfo.getProductSaleAttrList() == null) {
            return;
        }
        for (ProductSaleAttr saleAttr : productInfo.getProductSaleAttrList()) {
            if (saleAttr == null) {
                continue;
            }
            saleAttr.setProductId(spuId);
            if (saleAttr.getId() == null) {
                productSaleAttrMapper.insertSelective(saleAttr);
            } else {
                productSaleAttrMapper.updateByPrimaryKeySelective(saleAttr);
            }

            if (saleAttr.getProductSaleAttrValueList() == null) {
                continue;
            }
            for (ProductSaleAttrValue value : saleAttr.getProductSaleAttrValueList()) {
                if (value == null) {
                    continue;
                }
                value.setProductId(spuId);
                if (value.getSaleAttrId() == null) {
                    value.setSaleAttrId(saleAttr.getSaleAttrId());
                }
                if (value.getId() == null) {
                    productSaleAttrValueMapper.insertSelective(value);
                } else {
                    productSaleAttrValueMapper.updateByPrimaryKeySelective(value);
                }
            }
        }
        // 说明：这里只做新增/更新，不删除前端未提交的旧图片或旧销售属性。
    }

    @Override
    public List<ProductImage> findImagesByPid(Integer spuId) {
        if (spuId == null) {
            return Collections.emptyList();
        }
        ProductImageExample example = new ProductImageExample();
        example.createCriteria().andProductIdEqualTo(spuId.longValue());

        return productImageMapper.selectByExample(example);
    }

    @Override
    public List<ProductSaleAttr> findSaleAttrByPid(Integer spuId) {
        if (spuId == null) {
            return Collections.emptyList();
        }

        // 先查该 SPU 下的销售属性
        ProductSaleAttrExample attrExample = new ProductSaleAttrExample();
        attrExample.createCriteria().andProductIdEqualTo(spuId.longValue());
        List<ProductSaleAttr> saleAttrs = productSaleAttrMapper.selectByExample(attrExample);

        // 再按 productId + saleAttrId 查每个销售属性的属性值列表
        for (ProductSaleAttr saleAttr : saleAttrs) {
            ProductSaleAttrValueExample valueExample = new ProductSaleAttrValueExample();
            valueExample.createCriteria()
                    .andProductIdEqualTo(spuId.longValue())
                    .andSaleAttrIdEqualTo(saleAttr.getSaleAttrId());
            saleAttr.setProductSaleAttrValueList(productSaleAttrValueMapper.selectByExample(valueExample));
        }
        return saleAttrs;
    }

    @Override
    public List<ProductSaleAttr> findSPUSaleAttrAndCheck(Integer spuId, Integer skuId) {
        if (spuId == null || skuId == null) {
            return Collections.emptyList();
        }
        return productSaleAttrCustomMapper.selectSPUSaleAttrAndCheck(spuId, skuId);
    }

    @Override
    public ProductInfo findSPUBySkuId(Long skuId) {
        if (skuId == null) {
            return null;
        }
        SkuInfo skuInfo = skuInfoMapper.selectByPrimaryKey(skuId);
        if (skuInfo == null || skuInfo.getProductId() == null) {
            return null;
        }
        ProductInfo productInfo = productInfoMapper.selectByPrimaryKey(skuInfo.getProductId());
        if (productInfo == null) {
            return null;
        }
        if (productInfo.getTmId() != null) {
            Brand brand = brandMapper.selectByPrimaryKey(productInfo.getTmId());
            productInfo.setBrand(brand);
        }
        return productInfo;
    }
}
