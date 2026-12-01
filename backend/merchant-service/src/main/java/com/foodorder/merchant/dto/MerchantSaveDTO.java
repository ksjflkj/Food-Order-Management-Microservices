package com.foodorder.merchant.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantSaveDTO {
    private Long id;
    @NotBlank(message = "店铺名称不能为空")
    @Size(max = 80, message = "店铺名称不能超过80个字符")
    private String shopName;
    @Size(max = 255, message = "店铺Logo不能超过255个字符")
    private String shopLogo;
    @NotBlank(message = "店铺地址不能为空")
    @Size(max = 255, message = "店铺地址不能超过255个字符")
    private String address;
    @DecimalMin(value = "-180", message = "经度必须在-180至180之间")
    @DecimalMax(value = "180", message = "经度必须在-180至180之间")
    @Digits(integer = 3, fraction = 6, message = "经度最多保留6位小数")
    private BigDecimal longitude;
    @DecimalMin(value = "-90", message = "纬度必须在-90至90之间")
    @DecimalMax(value = "90", message = "纬度必须在-90至90之间")
    @Digits(integer = 2, fraction = 6, message = "纬度最多保留6位小数")
    private BigDecimal latitude;
    @Pattern(regexp = "GCJ-02", message = "店铺坐标仅支持GCJ-02坐标系")
    private String coordinateSystem;
    // 未携带坐标的旧客户端仍可编辑资料；明确清除另用标记，避免把缺省误当作删除。
    private boolean clearLocation;
    @NotBlank(message = "联系电话不能为空")
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "联系电话格式不正确")
    private String phone;
    @Size(max = 500, message = "店铺描述不能超过500个字符")
    private String description;
    @NotBlank(message = "营业执照不能为空")
    @Size(max = 255, message = "营业执照不能超过255个字符")
    private String businessLicense;

}
