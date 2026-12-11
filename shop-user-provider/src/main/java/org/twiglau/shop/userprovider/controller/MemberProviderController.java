package org.twiglau.shop.userprovider.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.twiglau.shop.common.pojo.Member;
import org.twiglau.shop.common.pojo.MemberReceiveAddress;
import org.twiglau.shop.common.service.IMemberService;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/shop/member")
@RequiredArgsConstructor
public class MemberProviderController {
    private final IMemberService memberService;

    @GetMapping("/{id}")
    public Member getById(@PathVariable("id") Long id) {
        return memberService.findById(id);
    }

    @GetMapping("/findAll")
    public List<Member> findAll() {
        return memberService.findAll();
    }

    @GetMapping("/findByName")
    public List<Member> findByName(@RequestParam("name") String name) {
        return memberService.findByUsername(name);
    }

    @PostMapping("/findByUsernameAndPwd")
    public Member findByUsernameAndPwd(@RequestBody Member member) {
        return  memberService.findByUsernameAndPwd(member);
    }

    @GetMapping("/getReceiveAddressByMemberId")
    public List<MemberReceiveAddress> getReceiveAddressByMemberId(@RequestParam("memberId") Long memberId) {
        return memberService.getReceiveAddressByMemberId(memberId);
    }

    @GetMapping("/getReceiveAddressByAddressId")
    public MemberReceiveAddress getReceiveAddressByAddressId(@RequestParam("addressId") Long addressId) {
        return  memberService.getReceiveAddressByAddrId(addressId);
    }
}
