package com.foodorder.seckill.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.stereotype.Component;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/** Performs management-route identity checks before request-body binding and validation. */
@Component
public class SeckillManagementAuthorizationInterceptor implements HandlerInterceptor {
    private static final PathPattern MERCHANT_PATH = PathPatternParser.defaultInstance.parse("/api/seckill/merchant/activities/**");
    private static final PathPattern ADMIN_PATH = PathPatternParser.defaultInstance.parse("/api/seckill/admin/**");

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String userId = request.getHeader(SecurityConstants.USER_ID_HEADER);
        if (userId == null || userId.isBlank()) throw new BusinessException(401, "用户未登录");

        String role = request.getHeader(SecurityConstants.USER_ROLE_HEADER);
        PathContainer path = (ServletRequestPathUtils.hasParsedRequestPath(request)
                ? ServletRequestPathUtils.getParsedRequestPath(request)
                : ServletRequestPathUtils.parseAndCache(request)).pathWithinApplication();
        if (MERCHANT_PATH.matches(path)) {
            if (!"USER".equals(role) && !"MERCHANT".equals(role)) throw new BusinessException(403, "无权操作");
        } else if (!ADMIN_PATH.matches(path) || !"ADMIN".equals(role)) {
            throw new BusinessException(403, "无权操作");
        }
        return true;
    }
}
