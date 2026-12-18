package com.poohu.app.data.repository

import com.poohu.app.data.model.HomeTab
import com.poohu.app.data.model.Post
import com.poohu.app.data.model.PostAuthor

interface FeedRepository {
    /** 返回对应首页标签的帖子流：推荐为全站混合，其余标签为各自板块内容。 */
    suspend fun getPosts(tab: HomeTab): List<Post>

    /** 列表页不带作者，按帖子 tid 单独补取真实昵称与头像；不支持的实现返回 null。 */
    suspend fun getPostAuthor(postId: Long): PostAuthor? = null
}