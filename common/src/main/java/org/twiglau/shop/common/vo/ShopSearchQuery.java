package org.twiglau.shop.common.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.twiglau.shop.common.pojo.SearchSkuInfo;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.Size;
import java.util.List;

/**
 * 页面搜索参数封装。继承 SearchSkuInfo 是因为页面也能直接通过 URL 选
 * 三级分类（catalog3Id）、品牌（brand，来自父类 skuAttrValueList 里）等。
 *
 * 校验注解说明：
 *   - currentPage / pageSize 用包装类型 Integer 才能让 @Min/@Max 生效
 *     （int 基本类型默认值 0 会被 @Min(1) 触发校验失败，而 Integer null 时 @Min 不触发）
 *   - keyword 选填，用 @Size(max=100) 只限制长度，不 @NotBlank
 *   - valueIds 选填，不校验（空 list 合法）
 */
@EqualsAndHashCode(callSuper = true)
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ShopSearchQuery extends SearchSkuInfo {

    /** 页面搜索关键字（选填，最多 100 字） */
    @Size(max = 100, message = "搜索关键字不能超过 100 个字符")
    private String keyword;

    /** 页码（从 1 开始，选填，默认 1；用 Integer 让 null 时 @Min 不触发） */
    @Min(value = 1, message = "页码至少从 1 开始")
    private Integer currentPage = 1;

    /** 每页条数（1-100，选填，默认 8） */
    @Min(value = 1, message = "每页条数至少 1 条")
    @Max(value = 100, message = "每页条数不能超过 100")
    private Integer pageSize = 8;

    /** 页面点击的平台属性值 id 列表（选填，多值，如 valueIds=252&valueIds=247） */
    private List<String> valueIds;
}
