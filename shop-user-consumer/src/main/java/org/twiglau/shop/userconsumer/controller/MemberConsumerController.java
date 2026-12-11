package org.twiglau.shop.userconsumer.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.twiglau.shop.common.feign.MemberClient;
import org.twiglau.shop.common.pojo.Member;
import org.twiglau.shop.common.pojo.MemberReceiveAddress;

import java.util.List;

/**
 * 用户服务消费方接口：全部通过 Feign 转发到 shop-user-provider。
 */
@RestController
@RequestMapping("/shop/member")
@RequiredArgsConstructor
public class MemberConsumerController {

    private final MemberClient memberClient;

    @GetMapping("/{id}")
    public Member findById(@PathVariable Long id) {
        return memberClient.findById(id);
    }

    @GetMapping("/findAll")
    public List<Member> findAll() {
        return memberClient.findAll();
    }

    @GetMapping("/findByName")
    public List<Member> findByUsername(@RequestParam String username) {
        return memberClient.findByUsername(username);
    }

    @PostMapping("/findByUsernameAndPwd")
    public Member findByUsernameAndPwd(@RequestBody Member member) {
        return memberClient.findByUsernameAndPwd(member);
    }

    @GetMapping("/getReceiveAddressByMemberId")
    public List<MemberReceiveAddress> getReceiveAddressByMemberId(@RequestParam Long memberId) {
        return memberClient.getReceiveAddressByMemberId(memberId);
    }

    @GetMapping("/getReceiveAddressByAddrId")
    public MemberReceiveAddress getReceiveAddressByAddrId(@RequestParam Long addressId) {
        return memberClient.getReceiveAddressByAddrId(addressId);
    }
}
