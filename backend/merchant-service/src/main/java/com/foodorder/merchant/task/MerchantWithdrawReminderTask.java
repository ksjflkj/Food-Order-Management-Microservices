package com.foodorder.merchant.task;
import com.foodorder.merchant.service.impl.MerchantWithdrawReminderService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MerchantWithdrawReminderTask {
    private final MerchantWithdrawReminderService reminders;
    public MerchantWithdrawReminderTask(MerchantWithdrawReminderService reminders) { this.reminders=reminders; }
    @Scheduled(fixedDelay=10000)
    public void remindDue() { reminders.tick(100); }
}
