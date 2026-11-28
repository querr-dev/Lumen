package app.querr.lumix.di

import android.content.Context
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import app.querr.lumix.BuildConfig
import app.querr.lumix.data.local.db.LumixDatabase
import app.querr.lumix.data.local.db.dao.ProfileDao
import app.querr.lumix.data.local.db.dao.SubscriptionDao
import app.querr.lumix.data.repository.LumixRepositoryImpl
import app.querr.lumix.domain.repository.LumixRepository
import app.querr.lumix.vpn.core.SingBoxCoreEngine
import app.querr.lumix.vpn.core.VpnCoreEngine
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideLumixDatabase(
        @ApplicationContext context: Context,
    ): LumixDatabase = Room.databaseBuilder(
        context,
        LumixDatabase::class.java,
        LumixDatabase.DATABASE_NAME,
    )
        .addMigrations(
            LumixDatabase.MIGRATION_1_2,
            LumixDatabase.MIGRATION_2_3,
        )
        .build()

    @Provides
    fun provideSubscriptionDao(db: LumixDatabase): SubscriptionDao = db.subscriptionDao()

    @Provides
    fun provideProfileDao(db: LumixDatabase): ProfileDao = db.profileDao()
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)

        if (BuildConfig.DEBUG) {
            builder.addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                },
            )
        }
        return builder.build()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {

    @Binds
    @Singleton
    abstract fun bindLumixRepository(impl: LumixRepositoryImpl): LumixRepository

    @Binds
    @Singleton
    abstract fun bindVpnCoreEngine(impl: SingBoxCoreEngine): VpnCoreEngine
}
