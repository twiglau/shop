package org.twiglau.shop.common.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class PageResult<T> {

    /* 总条数 */
    private long totalCount;
    /* 总页数 */
    private long totalPage;
    /* 封装页面的数据 */
    private List<T> pageData;
    /* 存储聚合查询出来的valueId */
    private List<Integer> valueIds;
}
