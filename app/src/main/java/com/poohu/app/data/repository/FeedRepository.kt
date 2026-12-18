package com.poohu.app.data.repository

import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostAuthor
import com.poohu.app.data.model.PostCategory

interface FeedRepository {
    /** 传入 null 表示「推荐」：返回全站混合信息流；分类则返回对应板块的真实帖子。 */
    suspend fun getPosts(category: PostCategory?): List<Post>

    /** 列表页不带作者，按帖子 tid 单独补取真实昵称与头像；不支持的实现返回 null。 */
    suspend fun getPostAuthor(postId: Long): PostAuthor? = null
}