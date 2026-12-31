package org.twiglau.shop.productprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.twiglau.shop.common.mapper.BaseCatalog1Mapper;
import org.twiglau.shop.common.mapper.BaseCatalog2Mapper;
import org.twiglau.shop.common.mapper.BaseCatalog3Mapper;
import org.twiglau.shop.common.pojo.*;
import org.twiglau.shop.common.service.IProductCategoryService;
import org.twiglau.shop.common.vo.CatalogNode;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProductCategoryServiceImpl implements IProductCategoryService {

    private final BaseCatalog1Mapper baseCatalog1Mapper;
    private final BaseCatalog2Mapper baseCatalog2Mapper;
    private final BaseCatalog3Mapper baseCatalog3Mapper;

    @Override
    public List<BaseCatalog1> findAll() {
        return baseCatalog1Mapper.selectByExample(new BaseCatalog1Example());
    }

    @Override
    public List<BaseCatalog2> findByCatalog1Id(Integer catalog1Id) {
        BaseCatalog2Example baseCatalog2Example = new BaseCatalog2Example();
        baseCatalog2Example.createCriteria().andCatalog1IdEqualTo(catalog1Id);

        return baseCatalog2Mapper.selectByExample(baseCatalog2Example);
    }

    @Override
    public List<BaseCatalog3> findByCatalog2Id(Integer catalog2Id) {
        BaseCatalog3Example baseCatalog3Example = new BaseCatalog3Example();
        baseCatalog3Example.createCriteria().andCatalog2IdEqualTo(catalog2Id.longValue());
        return baseCatalog3Mapper.selectByExample(baseCatalog3Example);
    }

    /**
     * 一次性查三张分类表并在内存组装三级树，避免首页逐级远程调用造成 N+1。
     */
    @Override
    public List<CatalogNode> buildCatalogTree() {
        List<BaseCatalog1> catalog1List = baseCatalog1Mapper.selectByExample(new BaseCatalog1Example());
        List<BaseCatalog2> catalog2List = baseCatalog2Mapper.selectByExample(new BaseCatalog2Example());
        List<BaseCatalog3> catalog3List = baseCatalog3Mapper.selectByExample(new BaseCatalog3Example());

        Map<Integer, List<BaseCatalog2>> catalog2ByCatalog1 = catalog2List.stream()
                .collect(Collectors.groupingBy(BaseCatalog2::getCatalog1Id));
        Map<Long, List<BaseCatalog3>> catalog3ByCatalog2 = catalog3List.stream()
                .collect(Collectors.groupingBy(BaseCatalog3::getCatalog2Id));

        return catalog1List.stream()
                .map(c1 -> new CatalogNode(
                        c1.getId().longValue(),
                        c1.getName(),
                        catalog2ByCatalog1.getOrDefault(c1.getId(), Collections.emptyList()).stream()
                                .map(c2 -> new CatalogNode(
                                        c2.getId().longValue(),
                                        c2.getName(),
                                        catalog3ByCatalog2.getOrDefault(c2.getId().longValue(), Collections.emptyList())
                                                .stream()
                                                .map(c3 -> new CatalogNode(c3.getId(), c3.getName(), Collections.emptyList()))
                                                .collect(Collectors.toList())))
                                .collect(Collectors.toList())))
                .collect(Collectors.toList());
    }
}
