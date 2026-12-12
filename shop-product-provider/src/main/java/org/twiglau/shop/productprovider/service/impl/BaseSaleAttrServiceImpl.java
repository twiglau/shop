package org.twiglau.shop.productprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.twiglau.shop.common.mapper.BaseSaleAttrMapper;
import org.twiglau.shop.common.pojo.BaseSaleAttr;
import org.twiglau.shop.common.pojo.BaseSaleAttrExample;
import org.twiglau.shop.common.service.IBaseSaleAttrService;

import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
public class BaseSaleAttrServiceImpl implements IBaseSaleAttrService {

    private final BaseSaleAttrMapper baseSaleAttrMapper;

    @Override
    public List<BaseSaleAttr> findAllBaseSaleAttr() {

        return baseSaleAttrMapper.selectByExample(new BaseSaleAttrExample());
    }
}
