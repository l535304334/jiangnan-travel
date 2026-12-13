package com.jiangnan.travel.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "司机注册请求")
public class DriverRegisterRequest {

    @NotBlank(message = "姓名不能为空")
    @Schema(description = "姓名")
    private String realName;

    @NotBlank(message = "身份证号不能为空")
    @Schema(description = "身份证号")
    private String idCard;

    @NotBlank(message = "驾驶证号不能为空")
    @Schema(description = "驾驶证号")
    private String driverLicense;

    @NotBlank(message = "车牌号不能为空")
    @Schema(description = "车牌号")
    private String carPlate;
}
