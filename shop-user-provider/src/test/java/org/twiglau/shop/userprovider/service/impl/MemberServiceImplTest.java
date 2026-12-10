package org.twiglau.shop.userprovider.service.impl;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.twiglau.shop.common.pojo.Member;
import org.twiglau.shop.common.service.IMemberService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 集成测试：连接真实 MySQL，验证 MemberMapper 的 SQL 能否查出数据。
 * <p>查询本身与注册中心无关，故关闭 Eureka 客户端，避免测试时去连 8000 端口。</p>
 * <p>前置条件：本地 MySQL 已启动、shop 库有 member 表、存在 id=10 的记录。</p>
 */
@SpringBootTest(properties = "eureka.client.enabled=false")
class MemberServiceImplTest {

    @Autowired
    private IMemberService memberService;

    @Test
    void findById() {
        Member member = memberService.findById(10L);

        assertNotNull(member, "id=10 的会员应存在");
        assertEquals(10L, member.getId());
        assertNotNull(member.getUsername(), "username 不应为空");
    }
}
