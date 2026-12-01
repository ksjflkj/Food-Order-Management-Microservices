package com.foodorder.marketing.vo;

import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PointSignInVO {
    private boolean signedIn;
    private LocalDate signDate;
    private Integer points;
    private Integer continuousDays;
    private Integer balance;

}
