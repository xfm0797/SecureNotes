package com.example.securenotes.domain.model

/** 生物识别解锁令牌常量，归属领域层，避免领域用例反向依赖 data 层加密实现。 */
object AuthConstants {
    const val UNLOCK_TOKEN = "securenotes::unlocked::v1"
}
