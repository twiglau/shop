package org.twiglau.shop.productprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.twiglau.shop.common.exception.LockStockException;
import org.twiglau.shop.common.mapper.SkuAttrValueMapper;
import org.twiglau.shop.common.mapper.SkuImageMapper;
import org.twiglau.shop.common.mapper.SkuInfoMapper;
import org.twiglau.shop.common.mapper.SkuSaleAttrValueMapper;
import org.twiglau.shop.common.pojo.*;
import org.twiglau.shop.common.service.ISKUService;
import org.twiglau.shop.common.vo.OrderItem;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SKUServiceImpl implements ISKUService {

    private final SkuInfoMapper skuInfoMapper;
    private final SkuImageMapper skuImageMapper;
    private final SkuAttrValueMapper skuAttrValueMapper;
    private final SkuSaleAttrValueMapper skuSaleAttrValueMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveSkuInfo(SkuInfo skuInfo) {
        // 1. sku 基本信息
        skuInfoMapper.insertSelective(skuInfo);
        Long skuId = skuInfo.getId();

        // 2. sku 图片
        List<SkuImage> imageList = skuInfo.getSkuImageList();
        if (imageList != null) {
            for (SkuImage skuImage : imageList) {
                skuImage.setId(null);
                skuImage.setSkuId(skuId);
                skuImageMapper.insertSelective(skuImage);
            }
        }

        // 3. sku 基本属性值
        List<SkuAttrValue> attrValueList = skuInfo.getSkuAttrValueList();
        if (attrValueList != null) {
            for (SkuAttrValue skuAttrValue : attrValueList) {
                skuAttrValue.setId(null);
                skuAttrValue.setSkuId(skuId);
                skuAttrValueMapper.insertSelective(skuAttrValue);
            }
        }

        // 4. sku 销售属性值
        List<SkuSaleAttrValue> saleAttrValueList = skuInfo.getSkuSaleAttrValueList();
        if (saleAttrValueList != null) {
            for (SkuSaleAttrValue skuSaleAttrValue : saleAttrValueList) {
                skuSaleAttrValue.setId(null);
                skuSaleAttrValue.setSkuId(skuId);
                skuSaleAttrValueMapper.insertSelective(skuSaleAttrValue);
            }
        }
    }

    @Override
    public SkuInfo findBySkuInfoId(Integer skuInfoId) {
        return null;
    }

    @Override
    public Map<String, Long> findSkuSaleAttrValuesBySpuId(Long spuId) {
        return Collections.emptyMap();
    }

    @Override
    public List<SkuInfo> findAll(Long catalog3Id) {
        // 1. 查基本列表（按 id 倒序，保证返回顺序稳定）
        SkuInfoExample infoExample = new SkuInfoExample();
        infoExample.createCriteria().andCatalog3IdEqualTo(catalog3Id);
        infoExample.setOrderByClause("id desc");
        List<SkuInfo> skuInfoList = skuInfoMapper.selectByExample(infoExample);
        if (skuInfoList.isEmpty()) {
            return skuInfoList;
        }

        List<Long> skuIds = skuInfoList.stream()
                .map(SkuInfo::getId)
                .collect(Collectors.toList());

        // 2. 一次性查出这些 sku 的全部基本属性值
        SkuAttrValueExample valueExample = new SkuAttrValueExample();
        valueExample.createCriteria().andSkuIdIn(skuIds);
        List<SkuAttrValue> attrValues = skuAttrValueMapper.selectByExample(valueExample);

        // 3. 按 skuId 分组，再回填；没有属性值的 sku 复用同一个空列表
        Map<Long, List<SkuAttrValue>> attrValuesBySkuId = attrValues.stream()
                .collect(Collectors.groupingBy(SkuAttrValue::getSkuId));

        skuInfoList.forEach(skuInfo -> skuInfo.setSkuAttrValueList(
                attrValuesBySkuId.getOrDefault(skuInfo.getId(), Collections.emptyList())));

        return skuInfoList;
    }

    @Override
    public String selectSkuIdByValueIds(String saleAttrValueIds) {
        return "";
    }

    @Override
    public BigDecimal findPriceBySkuId(Long skuId) {
        return null;
    }

    @Override
    public Map<Long, Boolean> getSkuStock(List<Long> skuIds) {
        return Collections.emptyMap();
    }

    @Override
    public void orderLockStock(List<OrderItem> orderItemList) throws LockStockException {

    }
}
