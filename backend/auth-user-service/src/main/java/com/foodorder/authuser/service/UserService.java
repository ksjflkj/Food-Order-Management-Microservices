package com.foodorder.authuser.service;

import com.foodorder.authuser.dto.LoginDTO;
import com.foodorder.authuser.dto.PasswordChangeDTO;
import com.foodorder.authuser.dto.PhoneUpdateDTO;
import com.foodorder.authuser.dto.RegisterDTO;
import com.foodorder.authuser.dto.ResetPasswordDTO;
import com.foodorder.authuser.dto.UserUpdateDTO;
import com.foodorder.authuser.vo.UserInfoVO;
import com.foodorder.authuser.vo.UserSummaryVO;

import java.util.List;
import java.util.Map;

public interface UserService {
    int MAX_SUMMARY_BATCH_SIZE = 100;

    void register(RegisterDTO registerDTO);

    default void register(RegisterDTO registerDTO, String ip, String userAgent) {
        register(registerDTO);
    }

    Map<String, Object> login(LoginDTO loginDTO);

    default Map<String, Object> login(LoginDTO loginDTO, String ip, String userAgent) {
        return login(loginDTO);
    }

    UserInfoVO getCurrentUserInfo(Long userId);

    void updateUserInfo(Long userId, UserUpdateDTO dto);

    void changePassword(Long userId, PasswordChangeDTO dto);

    default void changePassword(Long userId, PasswordChangeDTO dto, String ip, String userAgent) {
        changePassword(userId, dto);
    }

    void sendPhoneCode(String phone);

    void updatePhone(Long userId, PhoneUpdateDTO dto);

    UserSummaryVO getUserSummary(Long userId);

    List<UserSummaryVO> listUserSummaries(List<Long> userIds);

    Long countUsers();

    void promoteToMerchant(Long userId);

    void sendRegisterCode(String phone);

    void sendResetPasswordCode(String phone);

    void resetPassword(ResetPasswordDTO resetPasswordDTO);

    default void resetPassword(ResetPasswordDTO resetPasswordDTO, String ip, String userAgent) {
        resetPassword(resetPasswordDTO);
    }
}
