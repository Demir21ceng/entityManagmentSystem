    package org.eventhub.eventhub.service.impl;

    import lombok.RequiredArgsConstructor;
    import org.eventhub.eventhub.dto.users.UserRegisterRequestDto;
    import org.eventhub.eventhub.dto.users.UserResponseTokenDto;
    import org.eventhub.eventhub.entity.User;
    import org.eventhub.eventhub.exception.BusinessException;
    import org.eventhub.eventhub.exception.NotFoundException;
    import org.eventhub.eventhub.mapper.UserMapper;
    import org.eventhub.eventhub.repo.UserRepository;
    import org.eventhub.eventhub.security.JwtUtil;
    import org.eventhub.eventhub.service.UserServices;
    import org.springframework.security.core.userdetails.UsernameNotFoundException;
    import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
    import org.springframework.stereotype.Service;
    import org.springframework.transaction.annotation.Transactional;

    @Service
    @RequiredArgsConstructor
    public class UserServiceImpl implements UserServices {
        private final UserRepository userRepository;
        private final BCryptPasswordEncoder bCryptPasswordEncoder;
        private final UserMapper userMapper;
        private final JwtUtil jwtUtil;

        /**
         * Kullanıcı girişi işlemini gerçekleştirir.
         * Kullanıcı adı veya email ile giriş yapılabilir.
         * 
         * @param identifier Kullanıcı adı veya email adresi
         * @param password Düz metin şifre
         * @return Başarılı girişte JWT Access Token ve Refresh Token döner
         */
        public UserResponseTokenDto login(String identifier, String password) {
            // Kullanıcıyı veritabanında kullanıcı adı veya emaile göre ara
            User user = userRepository.findByUserNameOrEmail(identifier, identifier)
                    .orElseThrow(() -> new NotFoundException("Kullanıcı bulunamadı!"));

            // Şifre doğrulama işlemi (Bcrypt kullanılarak)
            checkPassword(password, user.getPassword());
            
            // Başarılı olursa JWT token üretip geri dön
            String accessToken = jwtUtil.createAccessToken(user.getId(), user.getRole().name());
            String refreshToken = jwtUtil.createRefreshToken(user.getId(), user.getRole().name());
            return new UserResponseTokenDto(accessToken, refreshToken);
        }

        /**
         * Refresh Token kullanarak yeni bir Access Token ve Refresh Token üretir.
         */
        public UserResponseTokenDto refreshToken(String refreshToken) {
            if (!jwtUtil.validateToken(refreshToken)) {
                throw new BusinessException("Geçersiz veya süresi dolmuş refresh token");
            }
            if ("access".equals(jwtUtil.getTokenType(refreshToken))) {
                throw new BusinessException("Access token ile yenileme yapılamaz");
            }

            String userId = jwtUtil.getUserIdFromToken(refreshToken);
            User user = userRepository.findById(Long.parseLong(userId))
                    .orElseThrow(() -> new NotFoundException("Kullanıcı bulunamadı!"));

            String newAccessToken = jwtUtil.createAccessToken(user.getId(), user.getRole().name());
            String newRefreshToken = jwtUtil.createRefreshToken(user.getId(), user.getRole().name());

            return new UserResponseTokenDto(newAccessToken, newRefreshToken);
        }

        /**
         * Şifrelerin eşleşip eşleşmediğini kontrol eder.
         * Bcrypt kullanıldığı için düz metin şifre hashlenerek veritabanındaki ile karşılaştırılır.
         */
        private void checkPassword(String rawPassword, String encodedPassword) {
            if (!bCryptPasswordEncoder.matches(rawPassword, encodedPassword)) {
                throw new BusinessException("Şifre hatalı!");
            }
        }

        /**
         * Yeni kullanıcı kaydını gerçekleştirir.
         * 
         * @param request Kayıt olmak isteyen kullanıcının bilgileri (DTO)
         * @return Başarı mesajı
         */
        @Transactional
        public String register(UserRegisterRequestDto request){
            // 1. Eşsizlik (Unique) Kontrolü: Bu email veya username kullanılıyor mu?
            if(userRepository.existsByEmail(request.getEmail()) || userRepository.existsByUserName(request.getUserName()))
                throw new BusinessException("Email or username already exists");
            
            // 2. DTO'yu Entity'e dönüştür
            User user = userMapper.toEntity(request);
            
            // 3. Şifreyi açık metin olarak DEĞİL, Bcrypt ile şifreleyerek kaydet
            user.setPassword(bCryptPasswordEncoder.encode(request.getPassword()));
            
            // 4. Veritabanına kaydet
            userRepository.save(user);
            return "user registered successfully";
        }

        @Override
        public User getUserById(Long id) {
            return userRepository.findById(id)
                    .orElseThrow(() -> new NotFoundException("Kullanıcı bulunamadı!"));
        }
    }
