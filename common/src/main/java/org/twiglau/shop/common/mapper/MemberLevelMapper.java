package org.twiglau.shop.common.mapper;

import org.apache.ibatis.annotations.Param;
import org.twiglau.shop.common.pojo.MemberLevel;
public interface MemberLevelMapper {
    /**
     * delete by primary key
     * @param id primaryKey
     * @return deleteCount
     */
    int deleteByPrimaryKey(Long id);

    /**
     * insert record to table
     * @param record the record
     * @return insert count
     */
    int insert(MemberLevel record);

    /**
     * insert record to table selective
     * @param record the record
     * @return insert count
     */
    int insertSelective(MemberLevel record);
    /**
     * select by primary key
     * @param id primary key
     * @return object by primary key
     */
    MemberLevel selectByPrimaryKey(Long id);
    /**
     * update record selective
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKeySelective(MemberLevel record);

    /**
     * update record
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKey(MemberLevel record);
}