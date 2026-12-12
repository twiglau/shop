package org.twiglau.shop.productprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.twiglau.shop.common.mapper.BaseCatalog1Mapper;
import org.twiglau.shop.common.mapper.BaseCatalog2Mapper;
import org.twiglau.shop.common.mapper.BaseCatalog3Mapper;
import org.twiglau.shop.common.pojo.*;
import org.twiglau.shop.common.service.IProductCategoryService;

import java.util.Collections;
import java.util.List;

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
}
