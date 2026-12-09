package com.example.securenotes.domain.util

/** 用完即擦除密码字符数组，避免明文口令长期驻留堆内存。归属领域层，供各层统一使用。 */
fun CharArray.wipe() = fill('\u0000')
