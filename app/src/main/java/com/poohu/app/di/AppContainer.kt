package com.poohu.app.di

import com.poohu.app.data.fake.FakeFeedRepository
import com.poohu.app.data.fake.FakeMatchRepository
import com.poohu.app.data.fake.FakeUserRepository
import com.poohu.app.data.repository.FeedRepository
import com.poohu.app.data.repository.MatchRepository
import com.poohu.app.data.repository.UserRepository

/**
 * 手写依赖容器（暂不引入 Hilt，减少构建复杂度）。
 * 每个字段都是接口类型：接入真实接口时，把 Fake 实现换成 Remote 实现即可，上层 ViewModel 零改动。
 */
interface AppContainer {
    val feedRepository: FeedRepository
    val matchRepository: MatchRepository
    val userRepository: UserRepository
}

class DefaultAppContainer : AppContainer {
    override val feedRepository: FeedRepository by lazy { FakeFeedRepository() }
    override val matchRepository: MatchRepository by lazy { FakeMatchRepository() }
    override val userRepository: UserRepository by lazy { FakeUserRepository() }
}