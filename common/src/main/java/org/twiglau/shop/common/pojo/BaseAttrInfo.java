package org.twiglau.shop.common.pojo;

import java.io.Serializable;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * BaseAttrInfo
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class BaseAttrInfo implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * 编号
     */
    private Long id;

    /**
     * 属性名称
     */
    private String attrName;

    private Long catalog3Id;

    /**
     * 启用：1 停用：0
     */
    private String isEnabled;

    /**
     * 属性值列表（自定义 mapper 一对多映射用）
     */
    private List<BaseAttrValue> attrValueList;
}