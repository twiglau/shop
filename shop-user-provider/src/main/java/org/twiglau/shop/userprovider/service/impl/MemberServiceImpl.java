package org.twiglau.shop.userprovider.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.twiglau.shop.common.mapper.MemberMapper;
import org.twiglau.shop.common.mapper.MemberReceiveAddressMapper;
import org.twiglau.shop.common.pojo.Member;
import org.twiglau.shop.common.pojo.MemberExample;
import org.twiglau.shop.common.pojo.MemberReceiveAddress;
import org.twiglau.shop.common.pojo.MemberReceiveAddressExample;
import org.twiglau.shop.common.service.IMemberService;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MemberServiceImpl implements IMemberService {

    private final MemberMapper memberMapper;

    private final MemberReceiveAddressMapper memberReceiveAddressMapper;

    @Override
    public Member findById(Long id) {
        return memberMapper.selectByPrimaryKey(id);
    }

    @Override
    public List<Member> findAll() {
        return memberMapper.selectByExample(new MemberExample());
    }

    @Override
    public List<Member> findByUsername(String username) {
        MemberExample example = new MemberExample();
        example.createCriteria().andUsernameLike("%" + username + "%");
        return memberMapper.selectByExample(example);
    }

    @Override
    public Member findByUsernameAndPwd(Member member) {
        MemberExample example = new MemberExample();
        example.createCriteria()
                .andUsernameEqualTo(member.getUsername())
                .andPasswordEqualTo(member.getPassword());
        List<Member> members = memberMapper.selectByExample(example);
        return members.isEmpty() ? null : members.get(0);
    }

    @Override
    public List<MemberReceiveAddress> getReceiveAddressByMemberId(Long memberId) {
        MemberReceiveAddressExample example = new MemberReceiveAddressExample();
        example.createCriteria().andMemberIdEqualTo(memberId);
        return memberReceiveAddressMapper.selectByExample(example);
    }

    @Override
    public MemberReceiveAddress getReceiveAddressByAddrId(Long addressId) {
        return memberReceiveAddressMapper.selectByPrimaryKey(addressId);
    }
}
