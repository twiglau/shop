package org.twiglau.shop.gateway.pojo;

import lombok.Data;

/**
 * 网关解析 JWT 所需的会员信息（只保留身份字段，与 auth-web 生成的 claims 对齐）。
 */
@Data
public class Member {
    private Long id;
    private String username;
}
