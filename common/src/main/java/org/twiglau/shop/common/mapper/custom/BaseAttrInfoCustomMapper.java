package org.twiglau.shop.common.mapper.custom;


import org.apache.ibatis.annotations.Param;
import org.twiglau.shop.common.mapper.BaseAttrInfoMapper;
import org.twiglau.shop.common.pojo.BaseAttrInfo;

import java.util.List;

public interface BaseAttrInfoCustomMapper extends BaseAttrInfoMapper {
    List<BaseAttrInfo> selectBaseAttrByValueIds(@Param("valueIds") List<Integer> valueIds);
}
