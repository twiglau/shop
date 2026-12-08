package org.twiglau.shop.common.mapper;

import org.apache.ibatis.annotations.Param;
import org.twiglau.shop.common.pojo.ShopMessage;
public interface ShopMessageMapper {
    /**
     * delete by primary key
     * @param messagaeId primaryKey
     * @return deleteCount
     */
    int deleteByPrimaryKey(Integer messagaeId);

    /**
     * insert record to table
     * @param record the record
     * @return insert count
     */
    int insert(ShopMessage record);

    /**
     * insert record to table selective
     * @param record the record
     * @return insert count
     */
    int insertSelective(ShopMessage record);
    /**
     * select by primary key
     * @param messagaeId primary key
     * @return object by primary key
     */
    ShopMessage selectByPrimaryKey(Integer messagaeId);
    /**
     * update record selective
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKeySelective(ShopMessage record);

    /**
     * update record
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKey(ShopMessage record);
}