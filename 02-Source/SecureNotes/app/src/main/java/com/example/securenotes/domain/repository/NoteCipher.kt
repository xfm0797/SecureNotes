package com.example.securenotes.domain.repository

/**
 * 字段级加解密端口（领域层定义，data 层 CryptoManager 实现）。
 *
 * Repository 依赖此接口而非具体实现，便于用 fake cipher 在纯 JVM 上验证
 * createdAt 保留、单条解密失败隔离等数据一致性逻辑。
 */
interface NoteCipher {
    fun encrypt(plainText: String): String
    fun decrypt(encoded: String): String
}
