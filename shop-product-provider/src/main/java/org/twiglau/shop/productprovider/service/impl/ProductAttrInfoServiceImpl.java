package org.twiglau.shop.productprovider.service.impl;


import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.twiglau.shop.common.mapper.BaseAttrInfoMapper;
import org.twiglau.shop.common.mapper.BaseAttrValueMapper;
import org.twiglau.shop.common.mapper.custom.BaseAttrInfoCustomMapper;
import org.twiglau.shop.common.pojo.BaseAttrInfo;
import org.twiglau.shop.common.pojo.BaseAttrInfoExample;
import org.twiglau.shop.common.pojo.BaseAttrValue;
import org.twiglau.shop.common.pojo.BaseAttrValueExample;
import org.twiglau.shop.common.service.IProductAttrInfoService;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProductAttrInfoServiceImpl implements IProductAttrInfoService {

    private final BaseAttrInfoMapper baseAttrInfoMapper;
    private final BaseAttrValueMapper baseAttrValueMapper;
    private final BaseAttrInfoCustomMapper baseAttrInfoCustomMapper;
    @Override
    public List<BaseAttrInfo> getAttrByCatalog3Id(Integer catalog3Id) {

        // 1. 查属性
        BaseAttrInfoExample infoExample = new BaseAttrInfoExample();
        infoExample.createCriteria().andCatalog3IdEqualTo(catalog3Id.longValue());
        List<BaseAttrInfo> baseAttrInfos = baseAttrInfoMapper.selectByExample(infoExample);
        if(baseAttrInfos.isEmpty()){
            return baseAttrInfos;
        }
        // 2. 一次性查出所有属性值（一条 in 查询）
        List<Long> attrIds = baseAttrInfos.stream().map(BaseAttrInfo::getId).collect(Collectors.toList());

        BaseAttrValueExample valueExample = new BaseAttrValueExample();
        valueExample.createCriteria().andAttrIdIn(attrIds);
        List<BaseAttrValue> allValues = baseAttrValueMapper.selectByExample(valueExample);

        // 3. 按 attrId 分组，回填
        Map<Long, List<BaseAttrValue>> valueMaps = allValues.stream().collect(Collectors.groupingBy(BaseAttrValue::getAttrId));

        baseAttrInfos.forEach(info -> {
            info.setAttrValueList(
                    valueMaps.getOrDefault(info.getId(), Collections.emptyList())
            );
        });

        return baseAttrInfos;
    }

    /**
     * 添加操作 + 修改操作
     * 添加操作：属性id为null，插入属性后由数据库回填自增id，再插入属性值
     * 修改操作：属性id不变，更新属性本身，删除该属性下的旧属性值后重新插入
     *
     * @param baseAttrInfo 接收页面的属性和属性值信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveAttrInfo(BaseAttrInfo baseAttrInfo) {
        List<BaseAttrValue> attrValues = baseAttrInfo.getAttrValueList();

        if (baseAttrInfo.getId() == null) {
            // 新增：id 交给数据库自增，避免前端误传 id 造成主键冲突
            baseAttrInfo.setId(null);
            baseAttrInfoMapper.insertSelective(baseAttrInfo);
        } else {
            // 修改：保留原 id，只更新属性本身
            baseAttrInfoMapper.updateByPrimaryKeySelective(baseAttrInfo);

            // 清掉这个属性下的旧属性值，按 attr_id 删
            BaseAttrValueExample valueExample = new BaseAttrValueExample();
            valueExample.createCriteria().andAttrIdEqualTo(baseAttrInfo.getId());
            baseAttrValueMapper.deleteByExample(valueExample);
        }

        if (attrValues == null || attrValues.isEmpty()) {
            return;
        }

        Long attrId = baseAttrInfo.getId();
        for (BaseAttrValue attrValue : attrValues) {
            attrValue.setId(null);
            attrValue.setAttrId(attrId);
            baseAttrValueMapper.insertSelective(attrValue);
        }
    }

    @Override
    public List<BaseAttrValue> getAttrValueByAttrId(Integer attrId) {

        BaseAttrValueExample baseAttrValueExample = new BaseAttrValueExample();
        baseAttrValueExample.createCriteria().andAttrIdEqualTo(attrId.longValue());
        return baseAttrValueMapper.selectByExample(baseAttrValueExample);
    }

    @Override
    public List<BaseAttrInfo> findByValueIds(List<Integer> valueIds) {
        return baseAttrInfoCustomMapper.selectBaseAttrByValueIds(valueIds);
    }
}
