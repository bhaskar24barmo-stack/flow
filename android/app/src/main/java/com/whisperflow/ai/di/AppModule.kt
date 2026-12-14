package com.whisperflow.ai.di

import android.content.Context
import androidx.room.Room
import com.whisperflow.ai.BuildConfig
import com.whisperflow.ai.core.ai.AiProvider
import com.whisperflow.ai.core.ai.BackendAiProvider
import com.whisperflow.ai.core.ai.LocalModel
import com.whisperflow.ai.core.ai.SmartLocalModel
import com.whisperflow.ai.core.ai.UnavailableLocalModel
import com.whisperflow.ai.core.auth.AccessTokenProvider
import com.whisperflow.ai.core.auth.AppConfig
import com.whisperflow.ai.core.auth.AuthRemoteClient
import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.core.auth.SecureTokenStore
import com.whisperflow.ai.core.auth.SupabaseAuthClient
import com.whisperflow.ai.core.auth.TokenStore
import com.whisperflow.ai.core.text.AppTextInserter
import com.whisperflow.ai.core.text.TextInserter
import com.whisperflow.ai.core.voice.BackendGroqSpeechToText
import com.whisperflow.ai.core.voice.SpeechSpeaker
import com.whisperflow.ai.core.voice.SpeechToText
import com.whisperflow.ai.core.voice.VoiceSpeaker
import com.whisperflow.ai.data.CloudSyncPort
import com.whisperflow.ai.data.CloudSyncRepository
import com.whisperflow.ai.data.SettingsRepository
import com.whisperflow.ai.data.SettingsSource
import com.whisperflow.ai.data.db.AppDatabase
import com.whisperflow.ai.data.db.ChatDao
import com.whisperflow.ai.data.db.DictationDao
import com.whisperflow.ai.data.db.OperatorLogDao
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppProvidesModule {

    @Provides
    @Singleton
    fun provideAppConfig(@ApplicationContext context: Context): AppConfig {
        val prefs = context.getSharedPreferences("flowba_client", Context.MODE_PRIVATE)
        val existingId = prefs.getString("guest_client_id", null)
        val guestId = if (!existingId.isNullOrBlank()) {
            existingId
        } else {
            val created = "flowba-android-${java.util.UUID.randomUUID().toString().replace("-", "").take(16)}"
            prefs.edit().putString("guest_client_id", created).apply()
            created
        }
        return AppConfig(
            backendUrl = BuildConfig.WHISPERFLOW_BACKEND_URL,
            supabaseUrl = BuildConfig.WHISPERFLOW_SUPABASE_URL,
            supabaseAnonKey = BuildConfig.WHISPERFLOW_SUPABASE_ANON_KEY,
            googleWebClientId = BuildConfig.WHISPERFLOW_GOOGLE_WEB_CLIENT_ID,
            guestClientId = guestId,
        )
    }

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
        if (BuildConfig.DEBUG) {
            // BASIC logging avoids leaking Authorization tokens or user speech in logcat.
            builder.addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                }
            )
        }
        return builder.build()
    }

    @Provides
    @Singleton
    fun provideClockEpochSec(): () -> Long = { System.currentTimeMillis() / 1000L }

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "whisperflow.db")
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .build()

    @Provides
    fun provideDictationDao(db: AppDatabase): DictationDao = db.dictationDao()

    @Provides
    fun provideChatDao(db: AppDatabase): ChatDao = db.chatDao()

    @Provides
    fun provideOperatorLogDao(db: AppDatabase): OperatorLogDao = db.operatorLogDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindsModule {

    @Binds
    @Singleton
    abstract fun bindTokenStore(impl: SecureTokenStore): TokenStore

    @Binds
    @Singleton
    abstract fun bindAuthRemoteClient(impl: SupabaseAuthClient): AuthRemoteClient

    @Binds
    @Singleton
    abstract fun bindAccessTokenProvider(impl: AuthRepository): AccessTokenProvider

    @Binds
    @Singleton
    abstract fun bindAiProvider(impl: BackendAiProvider): AiProvider

    @Binds
    @Singleton
    abstract fun bindLocalModel(impl: SmartLocalModel): LocalModel

    @Binds
    @Singleton
    abstract fun bindSpeechSpeaker(impl: VoiceSpeaker): SpeechSpeaker

    @Binds
    @Singleton
    abstract fun bindSpeechToText(impl: BackendGroqSpeechToText): SpeechToText

    @Binds
    @Singleton
    abstract fun bindAppTextInserter(impl: TextInserter): AppTextInserter

    @Binds
    @Singleton
    abstract fun bindSettingsSource(impl: SettingsRepository): SettingsSource

    @Binds
    @Singleton
    abstract fun bindCloudSyncPort(impl: CloudSyncRepository): CloudSyncPort
}
