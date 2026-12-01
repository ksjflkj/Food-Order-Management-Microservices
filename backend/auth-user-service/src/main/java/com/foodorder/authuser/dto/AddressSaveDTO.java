package com.foodorder.authuser.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AddressSaveDTO {
    private Long id;

    @NotBlank(message = "联系人不能为空")
    @Size(max = 50, message = "联系人长度不能超过50个字符")
    private String contactName;

    @NotBlank(message = "联系电话不能为空")
    @Size(max = 20, message = "联系电话长度不能超过20个字符")
    private String contactPhone;

    @Size(max = 50, message = "省份长度不能超过50个字符")
    private String province;
    @Size(max = 50, message = "城市长度不能超过50个字符")
    private String city;
    @Size(max = 50, message = "区县长度不能超过50个字符")
    private String district;

    @Pattern(regexp = "(?:[A-Z0-9][A-Z0-9_-]{0,31})?", message = "配送服务区域编码无效")
    private String serviceAreaCode;

    @NotBlank(message = "详细地址不能为空")
    @Size(max = 200, message = "详细地址长度不能超过200个字符")
    private String detailAddress;

    @Min(value = 0, message = "默认地址标记只能为0或1")
    @Max(value = 1, message = "默认地址标记只能为0或1")
    private Integer isDefault;

}
