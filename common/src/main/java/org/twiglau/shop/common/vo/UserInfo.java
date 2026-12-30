package org.twiglau.shop.common.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 购物车用户身份：登录用户带 userId/username，未登录用户只有 userKey（临时车标识）。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class UserInfo {

    /** 登录用户 id：作为 Redis 登录购物车 key（cart:{userId}） */
    private String userId;

    /** 登录名 */
    private String username;

    /** 临时用户 key：作为 Redis 临时购物车 key（cart:{userKey}） */
    private String userKey;
}
