package com.poohu.app.data.fake

import com.poohu.app.data.model.HomeTab
import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostCategory
import com.poohu.app.data.repository.FeedRepository
import kotlinx.coroutines.delay

/**
 * 首页信息流假数据源：模拟 350ms 网络延迟。
 * 接入真实接口时新建 RemoteFeedRepository implements FeedRepository，在 AppContainer 里替换。
 */
class FakeFeedRepository : FeedRepository {

    override suspend fun getPosts(tab: HomeTab): List<Post> {
        delay(350)
        val category = when (tab) {
            HomeTab.RECOMMEND -> null
            HomeTab.NBA, HomeTab.CBA -> PostCategory.BASKETBALL
            HomeTab.FOOTBALL -> PostCategory.FOOTBALL
            HomeTab.WALKING_STREET -> PostCategory.WALKING_STREET
            HomeTab.GEAR -> PostCategory.GEAR
        }
        val list = if (category == null) {
            SAMPLE_POSTS
        } else {
            SAMPLE_POSTS.filter { it.category == category }
        }
        return list.sortedWith(compareByDescending<Post> { it.isPinned }.thenByDescending { it.likes })
    }
}

private val SAMPLE_POSTS = listOf(
    Post(
        id = 1,
        category = PostCategory.WALKING_STREET,
        title = "【公告】Poohu 开发中，当前页面均为假数据",
        excerpt = "三个板块的框架已经搭好，接入真实接口后会在这里替换成实际内容。",
        author = "Poohu 小助手",
        publishedAt = "刚刚",
        views = 1024,
        replies = 8,
        likes = 66,
        isPinned = true,
    ),
    Post(
        id = 2,
        category = PostCategory.WALKING_STREET,
        title = "步行街的兄弟们，帮我看看这份工作能不能去",
        excerpt = "坐标赣州，做软件实施，试用期 6k 转正 7.5k，大小周，通勤单程 40 分钟，值不值得去？",
        author = "章贡老表",
        publishedAt = "12 分钟前",
        views = 12400,
        replies = 386,
        likes = 1024,
        isHot = true,
    ),
    Post(
        id = 3,
        category = PostCategory.BASKETBALL,
        title = "湖人最后两分钟的战术安排，到底是谁的问题？",
        excerpt = "连续两个回合都是同一个战术，防守端还漏了底角，看得人血压直接上来。",
        author = "紫金铁粉",
        publishedAt = "25 分钟前",
        views = 38600,
        replies = 912,
        likes = 2380,
        isHot = true,
    ),
    Post(
        id = 4,
        category = PostCategory.GEAR,
        title = "预算 500，求推荐一双适合小体重后卫的实战鞋",
        excerpt = "打法偏突破和急停跳投，场地以塑胶为主，看重抓地和包裹，脚型偏宽。",
        author = "球场小陀螺",
        publishedAt = "38 分钟前",
        views = 8600,
        replies = 214,
        likes = 351,
    ),
    Post(
        id = 5,
        category = PostCategory.FOOTBALL,
        title = "国足下一场世预赛名单出来了，这个中场配置你给几分",
        excerpt = "中场偏防守的球员偏多，前场创造力够不够用？大家理性讨论一下。",
        author = "越位线上的男人",
        publishedAt = "1 小时前",
        views = 45200,
        replies = 1280,
        likes = 876,
        isHot = true,
    ),
    Post(
        id = 6,
        category = PostCategory.WALKING_STREET,
        title = "租房遇到房东临时涨价，合同里没写清楚怎么办",
        excerpt = "签了一年，才住三个月房东就说周边都涨了，让我下个月开始每个月加两百。",
        author = "搬砖的猫",
        publishedAt = "1 小时前",
        views = 15800,
        replies = 532,
        likes = 640,
    ),
    Post(
        id = 7,
        category = PostCategory.BASKETBALL,
        title = "文班亚马这赛季的防守覆盖范围，放历史中锋里能排第几",
        excerpt = "场均盖帽和干扰投篮都断档领先，他这种机动性在以前的年代真的没见过。",
        author = "数据看球",
        publishedAt = "2 小时前",
        views = 28400,
        replies = 701,
        likes = 1590,
    ),
    Post(
        id = 8,
        category = PostCategory.FOOTBALL,
        title = "周末踢球拉伤了大腿后侧，养了三天还是疼，正常吗",
        excerpt = "急停的时候感觉被人拽了一下，现在走路没事，一发力就疼，要不要去医院拍个片？",
        author = "边路快马",
        publishedAt = "2 小时前",
        views = 5200,
        replies = 96,
        likes = 88,
    ),
    Post(
        id = 9,
        category = PostCategory.GEAR,
        title = "手胶、护踝、压缩裤，哪些装备是智商税",
        excerpt = "预算有限，想先把钱花在刀刃上，过来人说说哪些是真有用。",
        author = "装备党老李",
        publishedAt = "3 小时前",
        views = 11200,
        replies = 308,
        likes = 412,
    ),
    Post(
        id = 10,
        category = PostCategory.WALKING_STREET,
        title = "有没有人和我一样，通勤一个半小时还在坚持",
        excerpt = "每天早上六点半出门，晚上八点才到家，感觉一天下来只剩洗澡和睡觉的时间。",
        author = "早八打工人",
        publishedAt = "3 小时前",
        views = 21300,
        replies = 655,
        likes = 980,
    ),
    Post(
        id = 11,
        category = PostCategory.BASKETBALL,
        title = "野球场被一个一米七的后卫连续过掉，心态崩了",
        excerpt = "他变向太快了，我重心根本跟不上，有没有什么实用的防守脚步可以练？",
        author = "内线蓝领",
        publishedAt = "4 小时前",
        views = 9700,
        replies = 241,
        likes = 203,
    ),
    Post(
        id = 12,
        category = PostCategory.BASKETBALL,
        title = "CBA 新赛季今晚开打，大家看好哪支球队",
        excerpt = "外援政策调整之后各队实力拉近了不少，感觉今年季后赛名额会非常激烈。",
        author = "联赛观察员",
        publishedAt = "5 小时前",
        views = 17600,
        replies = 489,
        likes = 521,
    ),
    Post(
        id = 13,
        category = PostCategory.FOOTBALL,
        title = "英超这轮最佳进球，我投给那脚禁区外凌空",
        excerpt = "停球、转身、起脚一气呵成，这球慢放看了十遍还是觉得离谱。",
        author = "看球不熬夜",
        publishedAt = "6 小时前",
        views = 13400,
        replies = 302,
        likes = 705,
    ),
    Post(
        id = 14,
        category = PostCategory.WALKING_STREET,
        title = "第一次一个人去看演唱会，需要注意什么",
        excerpt = "买了看台票，散场估计很晚，是订附近的酒店还是打车回去？",
        author = "赣州小透明",
        publishedAt = "7 小时前",
        views = 7800,
        replies = 176,
        likes = 132,
    ),
    Post(
        id = 15,
        category = PostCategory.GEAR,
        title = "买了人生第一双千元球鞋，开箱给大家看看",
        excerpt = "做工比想象中好，上脚包裹很扎实，周末就去实战试试。",
        author = "攒钱买鞋",
        publishedAt = "昨天",
        views = 6400,
        replies = 118,
        likes = 264,
    ),
)