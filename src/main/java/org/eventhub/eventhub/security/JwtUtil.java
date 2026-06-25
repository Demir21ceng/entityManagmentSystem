package org.eventhub.eventhub.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.Date;

@Slf4j
@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secretString;

    @Value("${jwt.expiration}")
    private long validityInMilliseconds;

    @Value("${jwt.refresh-expiration}")
    private long refreshValidityInMilliseconds;

    /**
     * application.properties'ten alınan secret key'i kriptografik anahtara çevirir.
     * HS256 algoritması için anahtarın minimum 32 byte (256 bit) olması güvenlik için zorunludur.
     */
    private Key getKey() {
        byte[] keyBytes = secretString.getBytes();
        // HS256 için minimum 32 byte (256 bit) zorunlu
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("JWT secret en az 32 karakter olmalı!");
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    /**
     * Access Token (Erişim Jetonu) üretir.
     * Kısa sürelidir (örn: 15 dakika). API endpointlerine erişim için kullanılır.
     */
    public String createAccessToken(Long userId, String role) {
        return buildToken(userId, role, validityInMilliseconds, "access");
    }

    /**
     * Refresh Token (Yenileme Jetonu) üretir.
     * Uzun sürelidir (örn: 7 gün). Süresi dolan Access Token'ı yenilemek için kullanılır.
     */
    public String createRefreshToken(Long userId, String role) {
        return buildToken(userId, role, refreshValidityInMilliseconds, "refresh");
    }

    /**
     * JWT (JSON Web Token) oluşturma motoru.
     * Token'ın içine kullanıcı ID'si (subject), rolü ve tipi (access/refresh) gömülür.
     */
    private String buildToken(Long userId, String role, long expiry, String tokenType) {
        Claims claims = Jwts.claims().setSubject(String.valueOf(userId));
        claims.put("role", role); // Spring Security'deki yetki kontrolleri için
        claims.put("type", tokenType); // access mi refresh mi olduğunu token içine göm

        return Jwts.builder()
                .setClaims(claims) // Payload kısmı (veri)
                .setIssuedAt(new Date()) // Üretiliş tarihi
                .setExpiration(new Date(System.currentTimeMillis() + expiry)) // Bitiş tarihi
                .signWith(getKey()) // Algoritma otomatik seçilir (HS256+) ve imzalanır
                .compact(); // String haline getirilir
    }

    /**
     * Token içinden kullanıcı ID'sini (Subject) çıkarır.
     */
    public String getUserIdFromToken(String token) {
        return parseClaims(token).getSubject();
    }

    /**
     * Token içinden kullanıcının rolünü (Örn: ROLE_ADMIN) çıkarır.
     */
    public String getRoleFromToken(String token) {
        return (String) parseClaims(token).get("role");
    }

    /**
     * Token'ın tipini (access veya refresh) döner.
     */
    public String getTokenType(String token) {
        try {
            return (String) parseClaims(token).get("type");
        } catch (Exception e) {
            return null;
        }
    }

    public boolean validateToken(String token) {
        try {
            // Önce token boş mu kontrol et
            if (token == null || token.trim().isEmpty()) {
                return false;
            }
            Claims claims = parseClaims(token);
            if (claims.getExpiration().before(new Date())) {
                log.warn("Token süresi dolmuş");
                return false;
            }
            return true;
        } catch (io.jsonwebtoken.ExpiredJwtException e) {
            log.warn("Token süresi dolmuş: {}", e.getMessage());
        } catch (io.jsonwebtoken.MalformedJwtException e) {
            log.error("Hatalı token formatı: {}", e.getMessage());
        } catch (io.jsonwebtoken.security.SignatureException e) {
            log.error("Geçersiz imza: {}", e.getMessage());
        } catch (Exception e) {
            log.error("Token doğrulama hatası: {}", e.getMessage());
        }
        return false;
    }

    // Access token mı geldi, refresh token mı? Bunu kontrol et
    public boolean isAccessToken(String token) {
        try {
            return "access".equals(getTokenType(token));
        } catch (Exception e) {
            return false;
        }
    }
    private Claims parseClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(getKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
    }
}