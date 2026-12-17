package com.poohu.app.data.repository

import com.poohu.app.data.model.Match

interface MatchRepository {
    suspend fun getMatches(): List<Match>
}