package com.dfdx047.lsdelite.di

import android.content.Context
import com.dfdx047.lsdelite.data.repository.IModelRepository
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient

/** Factory para criar a implementação de IModelRepository. */
object ModelRepositoryFactory {
    fun create(context: Context, scope: CoroutineScope, client: OkHttpClient): IModelRepository {
        return ModelRepository(context, scope, client)
    }
}