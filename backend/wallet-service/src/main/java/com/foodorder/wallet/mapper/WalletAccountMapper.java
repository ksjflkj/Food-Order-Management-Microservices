package com.foodorder.wallet.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.wallet.entity.WalletAccount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

@Mapper
public interface WalletAccountMapper extends BaseMapper<WalletAccount> {

    /**
     * 按用户回查钱包账户并对命中行加锁，专供建账户撞 uk_wallet_account_user 后的幂等收敛使用。
     *
     * <p>必须是 {@code FOR UPDATE} 这样的「当前读」：建账户发生在 {@code @Transactional} 方法内，
     * REPEATABLE READ 的快照建立于冲突之前，普通 select 看不到对手事务刚插入的那一行，
     * 回查恒为 null，收敛逻辑会静默失效（看着幂等，实则仍抛 500）。
     */
    @Select("SELECT * FROM wallet_account WHERE user_id = #{userId} FOR UPDATE")
    WalletAccount selectByUserIdForUpdate(@Param("userId") Long userId);

    @Update("UPDATE wallet_account SET balance = balance + #{amount}, total_recharged = total_recharged + #{amount}, update_time = NOW() WHERE user_id = #{userId}")
    int increaseRecharge(@Param("userId") Long userId, @Param("amount") BigDecimal amount);

    @Update("UPDATE wallet_account SET balance = balance - #{amount}, total_paid = total_paid + #{amount}, update_time = NOW() WHERE user_id = #{userId} AND balance >= #{amount}")
    int decreaseForPayment(@Param("userId") Long userId, @Param("amount") BigDecimal amount);

    @Update("UPDATE wallet_account SET balance = balance + #{amount}, total_refunded = total_refunded + #{amount}, update_time = NOW() WHERE user_id = #{userId}")
    int increaseRefund(@Param("userId") Long userId, @Param("amount") BigDecimal amount);
}
