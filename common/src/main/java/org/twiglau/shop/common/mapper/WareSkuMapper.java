package org.twiglau.shop.common.mapper;

import org.apache.ibatis.annotations.Param;
import org.twiglau.shop.common.pojo.WareSku;
public interface WareSkuMapper {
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
    int insert(WareSku record);

    /**
     * insert record to table selective
     * @param record the record
     * @return insert count
     */
    int insertSelective(WareSku record);
    /**
     * select by primary key
     * @param id primary key
     * @return object by primary key
     */
    WareSku selectByPrimaryKey(Long id);
    /**
     * update record selective
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKeySelective(WareSku record);

    /**
     * update record
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKey(WareSku record);
}