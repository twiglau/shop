package org.twiglau.shop.common.mapper;

import org.apache.ibatis.annotations.Param;
import org.twiglau.shop.common.pojo.OrderDetail;
public interface OrderDetailMapper {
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
    int insert(OrderDetail record);

    /**
     * insert record to table selective
     * @param record the record
     * @return insert count
     */
    int insertSelective(OrderDetail record);
    /**
     * select by primary key
     * @param id primary key
     * @return object by primary key
     */
    OrderDetail selectByPrimaryKey(Long id);
    /**
     * update record selective
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKeySelective(OrderDetail record);

    /**
     * update record
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKey(OrderDetail record);
}