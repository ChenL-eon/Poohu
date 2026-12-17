package com.poohu.app.data.fake

import com.poohu.app.data.model.UserProfile
import com.poohu.app.data.repository.UserRepository
import kotlinx.coroutines.delay

/**
 * 「我的」页假数据源：演示一个已登录的用户资料，登录态后续接真实 Cookie。
 */
class FakeUserRepository : UserRepository {

    override suspend fun getProfile(): UserProfile {
        delay(300)
        return SAMPLE_PROFILE
    }
}

private val SAMPLE_PROFILE = UserProfile(
    nickname = "章贡老表",
    hupuId = "jr_1024001",
    level = 12,
    signature = "坐标赣州，白天搬砖，晚上看球。",
    joinedDays = 386,
    following = 42,
    followers = 128,
    postCount = 17,
    replyCount = 263,
)