package com.vaultflow.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * BYOK 凭据落库加密（AES-GCM，第 6 周）。
 * 主密钥仅由环境变量 APP_CRYPTO_KEY 注入；仓库内只保留占位默认值。
 * 密文格式：Base64(version(1) | IV(12) | ciphertext+tag)。
 */
@Service
public class CryptoService {

    private static final byte VERSION = 1;
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final String PLACEHOLDER = "change-me-in-environment-vaultflow-crypto-key";

    private final byte[] key;
    private final SecureRandom random = new SecureRandom();

    public CryptoService(@Value("${app.crypto.key:" + PLACEHOLDER + "}") String secret) {
        try {
            this.key = MessageDigest.getInstance("SHA-256")
                    .digest(secret.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("加密主密钥初始化失败", e);
        }
    }

    /** 加密明文，返回可直接落库的 Base64 字符串。 */
    public String encrypt(String plain) {
        if (plain == null) return null;
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] packed = new byte[1 + iv.length + encrypted.length];
            packed[0] = VERSION;
            System.arraycopy(iv, 0, packed, 1, iv.length);
            System.arraycopy(encrypted, 0, packed, 1 + iv.length, encrypted.length);
            return Base64.getEncoder().encodeToString(packed);
        } catch (Exception e) {
            throw new IllegalStateException("凭据加密失败", e);
        }
    }

    /** 解密落库密文；非法密文返回 null，避免脏数据导致接口整体失败。 */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) return null;
        try {
            byte[] packed = Base64.getDecoder().decode(stored);
            if (packed.length < 1 + IV_LENGTH + 16 || packed[0] != VERSION) return null;
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(packed, 1, iv, 0, IV_LENGTH);
            byte[] encrypted = new byte[packed.length - 1 - IV_LENGTH];
            System.arraycopy(packed, 1 + IV_LENGTH, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
