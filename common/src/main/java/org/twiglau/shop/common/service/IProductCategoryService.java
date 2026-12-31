package org.twiglau.shop.common.service;

import org.twiglau.shop.common.pojo.BaseCatalog1;
import org.twiglau.shop.common.pojo.BaseCatalog2;
import org.twiglau.shop.common.pojo.BaseCatalog3;
import org.twiglau.shop.common.vo.CatalogNode;

import java.util.List;

public interface IProductCategoryService {
    /**
     * 查询所有一级分类
     * @return
     */
    List<BaseCatalog1> findAll();

    /**
     * 根据一级分类id查询所有二级分类
     * @param catalog1Id 一级分类id
     * @return 一级分类下的所有二级分类
     */
    List<BaseCatalog2> findByCatalog1Id(Integer catalog1Id);

    /**
     * 根据二级分类id查询所有三级分类
     * @param catalog2Id 二级分类id
     * @return 二级分类下的所有三级分类
     */
    List<BaseCatalog3> findByCatalog2Id(Integer catalog2Id);

    /**
     * 查询完整三级分类树：一级 -> 二级 -> 三级
     */
    List<CatalogNode> buildCatalogTree();
}
