package com.foodorder.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.marketing.entity.PointAccount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PointAccountMapper extends BaseMapper<PointAccount> {

    // 写入与加锁合一，新账户和已有账户遵循相同的奖励/退款串行化顺序。
    @Insert("""
            INSERT INTO point_account (user_id) VALUES (#{userId})
            ON DUPLICATE KEY UPDATE user_id = #{userId}
            """)
    int ensureExists(@Param("userId") Long userId);

    /**
     * 按用户锁定积分账户，用于订单奖励/退款串行化及并发建户后的当前读。
     *
     * <p>必须是 {@code FOR UPDATE} 这样的「当前读」：建账户发生在 {@code @Transactional} 方法内，
     * REPEATABLE READ 的快照建立于冲突之前，普通 select 看不到对手事务刚插入的那一行，
     * 回查恒为 null，收敛逻辑会静默失效（看着幂等，实则仍抛 500）。
     */
    @Select("SELECT * FROM point_account WHERE user_id = #{userId} FOR UPDATE")
    PointAccount selectByUserIdForUpdate(@Param("userId") Long userId);

    /**
     * 原子增加积分余额与累计获得，返回影响行数。
     */
    @Update("UPDATE point_account SET balance = balance + #{points}, total_earned = total_earned + #{points}, "
            + "update_time = NOW() WHERE user_id = #{userId}")
    int increaseBalance(@Param("userId") Long userId, @Param("points") int points);

    // 原来源在同事务内减少待抵扣或保存暂存；不再扣 total_earned，避免重复撤回逻辑奖励。
    @Update("UPDATE point_account SET balance=balance-#{points}, update_time=NOW() WHERE user_id=#{userId}")
    int deductPendingDebt(@Param("userId") Long userId,@Param("points") int points);

    /**
     * 原子扣减积分余额，仅当余额足够时才扣减，返回影响行数用于判断是否扣减成功，防止并发透支。
     */
    @Update("UPDATE point_account SET balance = balance - #{points}, total_spent = total_spent + #{points}, "
            + "update_time = NOW() WHERE user_id = #{userId} AND balance >= #{points}")
    int decreaseBalance(@Param("userId") Long userId, @Param("points") int points);

    /**
     * 退款扣回订单奖励积分：**故意不带** {@code balance >= points} 栅栏，允许余额被扣成负数。
     *
     * <p>带栅栏（或按余额封顶）会留下一条套现路径：下单完成拿到 N 分 → 立刻把分兑换掉 →
     * 再申请退款，扣回时余额已是 0，能扣的也就是 0，奖励积分等于白拿。
     * 扣成负数后，{@link #decreaseBalance} 的栅栏会自然拦住后续兑换，
     * 用户需先把欠的分挣回来，债务由之后的签到/下单奖励抵平。
     *
     * <p>减的是 {@code total_earned} 而不是加 {@code total_spent}：这是对
     * {@link #increaseBalance} 那次奖励的**精确回滚**（奖励曾 +N 到 balance 与 total_earned），
     * 让账面回到"这笔奖励从未发生"。记成 total_spent 会把用户没花过的分算作已消费，
     * 若他本就兑换过同一批分，还会在 total_spent 里重复计一次。
     * 两种写法都维持 {@code balance = total_earned - total_spent}。
     */
    @Update("UPDATE point_account SET balance = balance - #{points}, total_earned = total_earned - #{points}, "
            + "update_time = NOW() WHERE user_id = #{userId}")
    int deductBalanceForClawback(@Param("userId") Long userId, @Param("points") int points);
}
