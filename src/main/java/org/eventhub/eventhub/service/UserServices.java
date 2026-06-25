package org.eventhub.eventhub.service;

import org.eventhub.eventhub.dto.users.UserRegisterRequestDto;
import org.eventhub.eventhub.dto.users.UserResponseTokenDto;

public interface UserServices {
    UserResponseTokenDto login(String username, String password);
    UserResponseTokenDto refreshToken(String refreshToken);

    String register(UserRegisterRequestDto request);
    org.eventhub.eventhub.entity.User getUserById(Long id);
}
