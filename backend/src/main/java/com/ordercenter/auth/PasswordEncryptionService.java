package com.ordercenter.auth;

import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Base64;

/**
 * 登录密码传输加密。
 *
 * 注意：这是应用层额外保护，不能替代 HTTPS/TLS。
 * 生产环境仍必须使用 HTTPS，否则攻击者仍可篡改公钥或进行中间人攻击。
 */
@Service
public class PasswordEncryptionService {

    private static final String TRANSFORMATION = "RSA/ECB/PKCS1Padding";
    private static final int KEY_SIZE = 2048;

    private final PrivateKey privateKey;
    private final String publicKeyPem;

    public PasswordEncryptionService() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(KEY_SIZE);
            KeyPair keyPair = generator.generateKeyPair();
            this.privateKey = keyPair.getPrivate();
            this.publicKeyPem = toPublicKeyPem(keyPair.getPublic());
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("初始化登录密码加密密钥失败", exception);
        }
    }

    public String publicKeyPem() {
        return publicKeyPem;
    }

    public String decrypt(String ciphertext) {
        try {
            byte[] encrypted = Base64.getDecoder().decode(ciphertext);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalArgumentException("登录密码解密失败", exception);
        }
    }

    private static String toPublicKeyPem(PublicKey publicKey) {
        String body = Base64.getMimeEncoder(64, new byte[]{'\n'})
                .encodeToString(publicKey.getEncoded());
        return "-----BEGIN PUBLIC KEY-----\n"
                + body
                + "\n-----END PUBLIC KEY-----";
    }
}
