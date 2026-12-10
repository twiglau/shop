package org.twiglau.shop.common.mapper;

import org.twiglau.shop.common.pojo.BaseAttrInfo;
import org.twiglau.shop.common.pojo.BaseAttrInfoExample;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface BaseAttrInfoMapper {
    long countByExample(BaseAttrInfoExample example);

    int deleteByExample(BaseAttrInfoExample example);

    int deleteByPrimaryKey(Long id);

    int insert(BaseAttrInfo record);

    int insertSelective(BaseAttrInfo record);

    List<BaseAttrInfo> selectByExample(BaseAttrInfoExample example);

    BaseAttrInfo selectByPrimaryKey(Long id);

    int updateByExampleSelective(@Param("record") BaseAttrInfo record, @Param("example") BaseAttrInfoExample example);

    int updateByExample(@Param("record") BaseAttrInfo record, @Param("example") BaseAttrInfoExample example);

    int updateByPrimaryKeySelective(BaseAttrInfo record);

    int updateByPrimaryKey(BaseAttrInfo record);
}