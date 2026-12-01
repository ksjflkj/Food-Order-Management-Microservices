-- 存量数据订正：把「已审核通过（merchant.status=1）」商家的 owner 用户角色补为 MERCHANT。
-- 背景：历史上审核通过只更新了 merchant.status，从未回写 user.role，导致这些商家登录后
-- 拿到的 JWT role 仍是 USER，查询商家通知时走 USER 分支，永远收不到「新订单待接单」等商家通知。
-- 依赖：user_db.user（01）与 merchant_db.merchant（02）均已建表。放在最后执行以保证依赖就绪。
-- 幂等：仅提升当前非 MERCHANT/ADMIN 的用户；重复执行不会产生副作用。
SET NAMES utf8mb4;

UPDATE `user_db`.`user` u
JOIN (
    SELECT DISTINCT `user_id`
    FROM `merchant_db`.`merchant`
    WHERE `status` = 1
) m ON m.`user_id` = u.`id`
SET u.`role` = 'MERCHANT'
WHERE u.`role` NOT IN ('MERCHANT', 'ADMIN');
