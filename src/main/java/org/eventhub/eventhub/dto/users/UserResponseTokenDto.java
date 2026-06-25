package org.eventhub.eventhub.dto.users;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class UserResponseTokenDto {
    private String accessToken;
    private String refreshToken;
}
