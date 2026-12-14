package com.ordercenter.auth.dto;

public record PublicKeyResponse(
        String algorithm,
        String publicKey
) {
}
