package com.poohu.app.data.repository

import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostCategory

interface FeedRepository {
    /** 传入 null 表示「推荐」：返回全部分类混合的信息流；置顶帖排在最前。 */
    suspend fun getPosts(category: PostCategory?): List<Post>
}