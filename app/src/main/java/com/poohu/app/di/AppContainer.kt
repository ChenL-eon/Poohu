package com.poohu.app.di

import android.content.Context
import com.poohu.app.data.fake.FakeMatchRepository
import com.poohu.app.data.fake.FakeUserRepository
import com.poohu.app.data.hupu.HupuCommunityRepository
import com.poohu.app.data.hupu.HupuCookieSession
import com.poohu.app.data.hupu.HupuFeedRepository
import com.poohu.app.data.hupu.HupuSpaceRepository
import com.poohu.app.data.hupu.HupuThreadRepository
import com.poohu.app.data.local.BrowsingHistoryStore
import com.poohu.app.data.remote.GitHubUpdateRepository
import com.poohu.app.data.remote.HupuMatchRepository
import com.poohu.app.data.repository.FeedRepository
import com.poohu.app.data.repository.MatchRepository
import com.poohu.app.data.repository.SettingsRepository
import com.poohu.app.data.repository.UpdateRepository
import com.poohu.app.data.repository.UserRepository
import com.poohu.app.data.settings.DataStoreSettingsRepository

/**
 * 手写依赖容器（暂不引入 Hilt，减少构建复杂度）。
 * 每个字段都是接口类型：接入真实接口时，把 Fake 实现换成 Remote 实现即可，上层 ViewModel 零改动。
 */
interface AppContainer {
    val feedRepository: FeedRepository
    val matchRepository: MatchRepository

    /** 真实赛程不可用时的演示数据兜底 */
    val fallbackMatchRepository: MatchRepository
    val userRepository: UserRepository
    val settingsRepository: SettingsRepository
    val updateRepository: UpdateRepository
    val cookieSession: HupuCookieSession
    val communityRepository: HupuCommunityRepository
    val spaceRepository: HupuSpaceRepository
    val threadRepository: HupuThreadRepository
    val historyStore: BrowsingHistoryStore
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val appContext = context.applicationContext

    override val feedRepository: FeedRepository by lazy { HupuFeedRepository() }
    override val matchRepository: MatchRepository by lazy { HupuMatchRepository() }
    override val fallbackMatchRepository: MatchRepository by lazy { FakeMatchRepository() }
    override val userRepository: UserRepository by lazy { FakeUserRepository() }
    override val settingsRepository: SettingsRepository by lazy {
        DataStoreSettingsRepository(appContext)
    }
    override val updateRepository: UpdateRepository by lazy { GitHubUpdateRepository() }
    override val cookieSession: HupuCookieSession by lazy { HupuCookieSession(appContext) }
    override val communityRepository: HupuCommunityRepository by lazy {
        HupuCommunityRepository(cookieSession)
    }
    override val spaceRepository: HupuSpaceRepository by lazy {
        HupuSpaceRepository(cookieSession)
    }
    override val threadRepository: HupuThreadRepository by lazy {
        HupuThreadRepository(cookieSession)
    }
    override val historyStore: BrowsingHistoryStore by lazy {
        BrowsingHistoryStore(appContext)
    }
}