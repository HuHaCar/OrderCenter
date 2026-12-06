import JSEncrypt from 'jsencrypt'
import { rawHttp } from '@/api/raw'
import type { ApiResponse } from '@/api/http'

interface PublicKeyResponse {
  algorithm: string
  publicKey: string
}

/**
 * 用后端 RSA 公钥加密登录密码。
 * 注意：应用层加密不能替代 HTTPS，生产环境仍必须启用 TLS。
 */
export async function encryptPassword(password: string): Promise<string> {
  const { data } = await rawHttp.get<ApiResponse<PublicKeyResponse>>(
    '/auth/public-key',
  )
  if (data.code !== 0 || !data.data?.publicKey) {
    throw new Error(data.message || '获取登录公钥失败')
  }

  const encryptor = new JSEncrypt()
  encryptor.setPublicKey(data.data.publicKey)
  const encrypted = encryptor.encrypt(password)
  if (!encrypted) {
    throw new Error('登录密码加密失败')
  }
  return encrypted
}
