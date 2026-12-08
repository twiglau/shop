package org.twiglau.shop.common.mapper;

import org.apache.ibatis.annotations.Param;
import org.twiglau.shop.common.pojo.BaseCatalog1;
public interface BaseCatalog1Mapper {
    /**
     * delete by primary key
     * @param id primaryKey
     * @return deleteCount
     */
    int deleteByPrimaryKey(Integer id);

    /**
     * insert record to table
     * @param record the record
     * @return insert count
     */
    int insert(BaseCatalog1 record);

    /**
     * insert record to table selective
     * @param record the record
     * @return insert count
     */
    int insertSelective(BaseCatalog1 record);
    /**
     * select by primary key
     * @param id primary key
     * @return object by primary key
     */
    BaseCatalog1 selectByPrimaryKey(Integer id);
    /**
     * update record selective
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKeySelective(BaseCatalog1 record);

    /**
     * update record
     * @param record the updated record
     * @return update count
     */
    int updateByPrimaryKey(BaseCatalog1 record);
}