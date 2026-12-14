package org.twiglau.shop.productprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.twiglau.shop.common.exception.LockStockException;
import org.twiglau.shop.common.mapper.SkuAttrValueMapper;
import org.twiglau.shop.common.mapper.SkuImageMapper;
import org.twiglau.shop.common.mapper.SkuInfoMapper;
import org.twiglau.shop.common.mapper.SkuSaleAttrValueMapper;
import org.twiglau.shop.common.mapper.custom.SkuInfoCustomMapper;
import org.twiglau.shop.common.mapper.custom.WareSkuCustomMapper;
import org.twiglau.shop.common.pojo.*;
import org.twiglau.shop.common.service.ISKUService;
import org.twiglau.shop.common.vo.OrderItem;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SKUServiceImpl implements ISKUService {

    private final SkuInfoMapper skuInfoMapper;
    private final SkuImageMapper skuImageMapper;
    private final SkuAttrValueMapper skuAttrValueMapper;
    private final SkuSaleAttrValueMapper skuSaleAttrValueMapper;
    private final SkuInfoCustomMapper skuInfoCustomMapper;
    private final WareSkuCustomMapper wareSkuCustomMapper;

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
    public String selectSkuIdByValueIds(Long spuId, List<Long> saleAttrValueIds) {
        if (saleAttrValueIds == null || saleAttrValueIds.isEmpty()) {
            return null;
        }

        // 去重 + 升序，保证与 SQL 中 GROUP_CONCAT(... ORDER BY ...) 的拼接结果一致
        String valueKey = saleAttrValueIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .map(String::valueOf)
                .collect(Collectors.joining("#"));

        if (valueKey.isEmpty()) {
            return null;
        }
        return skuInfoCustomMapper.selectBySaleAttrValueIds(spuId, valueKey);
    }

    @Override
    public BigDecimal findPriceBySkuId(Long skuId) {
        SkuInfo skuInfo = skuInfoMapper.selectByPrimaryKey(skuId);
        if (skuInfo == null || skuInfo.getPrice() == null) {
            return null;
        }
        // BigDecimal.valueOf(double) 走 Double.toString，避免 new BigDecimal(double) 的二进制精度误差
        return BigDecimal.valueOf(skuInfo.getPrice());
    }

    @Override
    public Map<Long, Boolean> getSkuStock(List<Long> skuIds) {
        Map<Long, Boolean> stockMap = new HashMap<>();
        if (skuIds == null || skuIds.isEmpty()) {
            return stockMap;
        }

        // 默认全部无货，保证每个入参 skuId 都有返回值，调用方取 map.get 不会拿到 null
        skuIds.forEach(skuId -> stockMap.put(skuId, false));

        // 一条 SQL 聚合出每个 sku 的可用库存（多仓库自动累加），没有记录的 sku 不会返回
        List<Map<String, Object>> stockRows = wareSkuCustomMapper.getSkuStockBatch(skuIds);
        for (Map<String, Object> row : stockRows) {
            Object skuIdValue = row.get("skuId");
            Object availableValue = row.get("available");
            if (skuIdValue == null || availableValue == null) {
                continue;
            }
            Long skuId = ((Number) skuIdValue).longValue();
            stockMap.put(skuId, ((Number) availableValue).doubleValue() > 0);
        }

        return stockMap;
    }

    @Override
    public void orderLockStock(List<OrderItem> orderItemList) throws LockStockException {

    }
}
