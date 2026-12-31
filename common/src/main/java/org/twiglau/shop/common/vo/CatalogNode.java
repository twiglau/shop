package org.twiglau.shop.common.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 首页分类树节点：一级分类的 children 为二级分类，二级分类的 children 为三级分类。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CatalogNode implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String name;

    private List<CatalogNode> children;
}
