package com.poohu.app.data.repository

import com.poohu.app.data.update.AppUpdate

/** 应用更新检查。上层只依赖这个接口，具体从哪个渠道查由实现决定。 */
interface UpdateRepository {
    /**
     * 检查是否有比 [currentVersion] 更新的版本。
     * 已是最新返回 null；网络或解析失败时抛出异常。
     */
    suspend fun checkForUpdate(currentVersion: String): AppUpdate?
}