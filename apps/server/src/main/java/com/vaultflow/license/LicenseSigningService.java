package com.vaultflow.license;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 激活凭证签名（RSA-2048 / SHA256withRSA）。
 * 公钥下发给客户端做离线验签；私钥仅从 APP_LICENSE_PRIVATE_KEY 环境变量或本机私有目录读取，绝不入库。
 * 客户端在断网期间凭签名凭证 + 30 天宽限期继续使用 Pro 能力。
 */
@Service
public class LicenseSigningService {

    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final ObjectMapper mapper;

    public LicenseSigningService(
            ObjectMapper mapper,
            @Value("${app.license.private-key:}") String envPrivate,
            @Value("${app.license.public-key:}") String envPublic,
            @Value("${app.license.key-dir:${user.home}/.vaultflow/license-keys}") String keyDir) throws Exception {
        this.mapper = mapper;
        Path dir = Paths.get(keyDir);
        if (envPrivate != null && !envPrivate.isBlank() && envPublic != null && !envPublic.isBlank()) {
            this.privateKey = decodePrivate(envPrivate);
            this.publicKey = decodePublic(envPublic);
            return;
        }
        Path privFile = dir.resolve("license-private.der");
        Path pubFile = dir.resolve("license-public.der");
        if (Files.exists(privFile) && Files.exists(pubFile)) {
            this.privateKey = decodePrivate(Base64.getEncoder().encodeToString(Files.readAllBytes(privFile)));
            this.publicKey = decodePublic(Base64.getEncoder().encodeToString(Files.readAllBytes(pubFile)));
            return;
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        Files.createDirectories(dir);
        Files.write(privFile, pair.getPrivate().getEncoded());
        Files.write(pubFile, pair.getPublic().getEncoded());
        try {
            Files.setPosixFilePermissions(privFile, java.util.Set.of(java.nio.file.attribute.PosixFilePermission.OWNER_READ,
                    java.nio.file.attribute.PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException ignored) {
            // Windows 不支持 POSIX 权限，目录本身位于用户目录
        }
        this.privateKey = pair.getPrivate();
        this.publicKey = pair.getPublic();
    }

    /** 返回 PEM 格式公钥，供客户端 WebCrypto 离线验签。 */
    public String publicKeyPem() {
        String body = Base64.getMimeEncoder(64, new byte[] {'\n'})
                .encodeToString(publicKey.getEncoded());
        return "-----BEGIN PUBLIC KEY-----\n" + body + "\n-----END PUBLIC KEY-----\n";
    }

    /** 签发 base64url(payload).base64url(signature)。 */
    public String sign(String userId, String planType, long expireEpochSec, int quota, String deviceFingerprint) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sub", userId);
            payload.put("plan", planType);
            payload.put("exp", expireEpochSec);
            payload.put("quota", quota);
            payload.put("dev", deviceFingerprint == null ? "" : deviceFingerprint);
            payload.put("iat", System.currentTimeMillis() / 1000);
            payload.put("jti", java.util.UUID.randomUUID().toString());
            String encoded = b64url(mapper.writeValueAsBytes(payload));
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update(encoded.getBytes(StandardCharsets.US_ASCII));
            return encoded + "." + b64url(signature.sign());
        } catch (Exception e) {
            throw new IllegalStateException("激活凭证签发失败", e);
        }
    }

    /** 服务端自检：验证签名有效性。 */
    public boolean verify(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 2) return false;
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(publicKey);
            signature.update(parts[0].getBytes(StandardCharsets.US_ASCII));
            return signature.verify(b64urlDecode(parts[1]));
        } catch (Exception e) {
            return false;
        }
    }

    private static PrivateKey decodePrivate(String base64) throws Exception {
        String clean = stripPem(base64, "PRIVATE KEY");
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getMimeDecoder().decode(clean)));
    }

    private static PublicKey decodePublic(String base64) throws Exception {
        String clean = stripPem(base64, "PUBLIC KEY");
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getMimeDecoder().decode(clean)));
    }

    private static String stripPem(String value, String label) {
        return value.replace("-----BEGIN " + label + "-----", "")
                .replace("-----END " + label + "-----", "")
                .replaceAll("\\s+", "");
    }

    private static String b64url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] b64urlDecode(String value) {
        return Base64.getUrlDecoder().decode(value);
    }
}
