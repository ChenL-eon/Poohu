package com.poohu.app.data.repository

import com.poohu.app.data.model.UserProfile

interface UserRepository {
    suspend fun getProfile(): UserProfile
}