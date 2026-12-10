package org.twiglau.shop.common.mapper;

import org.twiglau.shop.common.pojo.MemberReceiveAddress;
import org.twiglau.shop.common.pojo.MemberReceiveAddressExample;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface MemberReceiveAddressMapper {
    long countByExample(MemberReceiveAddressExample example);

    int deleteByExample(MemberReceiveAddressExample example);

    int deleteByPrimaryKey(Long id);

    int insert(MemberReceiveAddress record);

    int insertSelective(MemberReceiveAddress record);

    List<MemberReceiveAddress> selectByExample(MemberReceiveAddressExample example);

    MemberReceiveAddress selectByPrimaryKey(Long id);

    int updateByExampleSelective(@Param("record") MemberReceiveAddress record, @Param("example") MemberReceiveAddressExample example);

    int updateByExample(@Param("record") MemberReceiveAddress record, @Param("example") MemberReceiveAddressExample example);

    int updateByPrimaryKeySelective(MemberReceiveAddress record);

    int updateByPrimaryKey(MemberReceiveAddress record);
}