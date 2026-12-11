package org.twiglau.shop.common.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.twiglau.shop.common.pojo.Member;
import org.twiglau.shop.common.pojo.MemberReceiveAddress;

import java.util.List;

/**
 * 用户服务 Feign 客户端。
 * <p>value 取服务提供者的 spring.application.name，由 Eureka 解析为真实地址。</p>
 */
@FeignClient("shop-user-provider")
public interface MemberClient {

    @GetMapping("/shop/member/{id}")
    Member findById(@PathVariable("id") Long id);

    @GetMapping("/shop/member/findAll")
    List<Member> findAll();

    @GetMapping("/shop/member/findByName")
    List<Member> findByUsername(@RequestParam("name") String username);

    @PostMapping("/shop/member/findByUsernameAndPwd")
    Member findByUsernameAndPwd(@RequestBody Member member);

    @GetMapping("/shop/member/getReceiveAddressByMemberId")
    List<MemberReceiveAddress> getReceiveAddressByMemberId(@RequestParam("memberId") Long memberId);

    @GetMapping("/shop/member/getReceiveAddressByAddressId")
    MemberReceiveAddress getReceiveAddressByAddrId(@RequestParam("addressId") Long addressId);
}
