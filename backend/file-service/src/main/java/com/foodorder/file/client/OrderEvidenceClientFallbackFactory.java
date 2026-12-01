package com.foodorder.file.client;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.*;
import com.foodorder.file.client.dto.*;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

@Component
public class OrderEvidenceClientFallbackFactory implements FallbackFactory<OrderEvidenceClient> {
    @Override public OrderEvidenceClient create(Throwable cause) {
        return new OrderEvidenceClient() {
            private BusinessException unavailable() { return new BusinessException(503,"凭证权限服务暂不可用，请稍后重试",OutcomeStatus.UNKNOWN); }
            public Result<EvidencePermitDTO> reserve(Long userId,EvidenceUploadCommand command) { throw unavailable(); }
            public Result<EvidencePermitDTO> ready(Long userId,Long id) { throw unavailable(); }
            public Result<EvidencePermitDTO> permit(Long userId,String role,Long id) { throw unavailable(); }
            public Result<EvidencePermitDTO> retire(Long userId,Long id) { throw unavailable(); }
        };
    }
}
