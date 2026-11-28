package com.example.inventariostock.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.inventariostock.data.DatosSesion
import com.example.inventariostock.data.ProductoRepository
import com.example.inventariostock.data.TokenStore
import com.example.inventariostock.data.Transacciones
import com.example.inventariostock.data.TransaccionesRoom
import com.example.inventariostock.data.local.AppDatabase
import com.example.inventariostock.data.local.MovimientoDao
import com.example.inventariostock.data.local.ProductoDao
import com.example.inventariostock.data.remote.ApiConfig
import com.example.inventariostock.data.remote.ApiService
import com.example.inventariostock.data.remote.AuthInterceptor
import com.example.inventariostock.data.remote.SesionRefresher
import com.example.inventariostock.data.remote.TokenAuthenticator
import com.example.inventariostock.data.remote.BaseUrlInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // v1 -> v2: se agrega el QR del producto y el estado de sincronizacion a los movimientos.
    // El QR de los movimientos existentes se recupera por el nombre del producto; los movimientos
    // quedan pendientes (sincronizado = 0) y se enviaran al servidor en la primera sincronizacion.
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE movimientos ADD COLUMN codigoQR TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE movimientos ADD COLUMN sincronizado INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                "UPDATE movimientos SET codigoQR = COALESCE(" +
                        "(SELECT p.codigoQR FROM productos p WHERE p.nombre = movimientos.producto LIMIT 1), '')"
            )
        }
    }

    @Provides
    @Singleton
    fun provideTokenStore(
        @ApplicationContext context: Context
    ): TokenStore {

        return TokenStore(context)
    }

    @Provides
    @Singleton
    fun provideDatosSesion(
        tokenStore: TokenStore
    ): DatosSesion {

        return tokenStore
    }

    // Sin allowMainThreadQueries: todas las consultas son suspend y corren fuera del hilo principal
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): AppDatabase {

        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "inventario_db"
        )
            .addMigrations(MIGRATION_1_2)
            .build()
    }

    @Provides
    @Singleton
    fun provideTransacciones(
        db: AppDatabase
    ): Transacciones {

        return TransaccionesRoom(db)
    }

    @Provides
    @Singleton
    fun provideProductoDao(
        db: AppDatabase
    ): ProductoDao {

        return db.productoDao()
    }

    @Provides
    @Singleton
    fun provideMovimientoDao(
        db: AppDatabase
    ): MovimientoDao {

        return db.movimientoDao()
    }

    @Provides
    @Singleton
    fun provideRepository(
        productoDao: ProductoDao,
        movimientoDao: MovimientoDao,
        apiService: ApiService,
        sesion: DatosSesion,
        transacciones: Transacciones
    ): ProductoRepository {

        return ProductoRepository(
            productoDao,
            movimientoDao,
            apiService,
            sesion,
            transacciones
        )
    }

    @Module
    @InstallIn(SingletonComponent::class)
    object NetworkModule {

        /** Cliente sin interceptores de sesion: lo usa SesionRefresher para llamar a /api/auth/refresh. */
        @Provides
        @Singleton
        fun provideSesionRefresher(
            tokenStore: TokenStore
        ): SesionRefresher {
            val cliente = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
            return SesionRefresher(tokenStore, cliente)
        }

        @Provides
        @Singleton
        fun provideAuthInterceptor(
            tokenStore: TokenStore,
            refresher: SesionRefresher
        ): AuthInterceptor {
            return AuthInterceptor(tokenStore, refresher)
        }

        @Provides
        @Singleton
        fun provideTokenAuthenticator(
            tokenStore: TokenStore,
            refresher: SesionRefresher
        ): TokenAuthenticator {
            return TokenAuthenticator(tokenStore, refresher)
        }

        @Provides
        @Singleton
        fun provideBaseUrlInterceptor(
            tokenStore: TokenStore
        ): BaseUrlInterceptor {
            return BaseUrlInterceptor(tokenStore)
        }

        @Provides
        @Singleton
        fun provideOkHttp(
            baseUrl: BaseUrlInterceptor,
            auth: AuthInterceptor,
            authenticator: TokenAuthenticator
        ): OkHttpClient {

            return OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(baseUrl)
                .addInterceptor(auth)
                .authenticator(authenticator)
                .build()
        }

        @Provides
        @Singleton
        fun provideRetrofit(
            client: OkHttpClient
        ): Retrofit {

            return Retrofit.Builder()
                .baseUrl(ApiConfig.BASE_URL_RETROFIT)
                .client(client)
                .addConverterFactory(
                    GsonConverterFactory.create()
                )
                .build()
        }

        @Provides
        @Singleton
        fun provideApiService(
            retrofit: Retrofit
        ): ApiService {

            return retrofit.create(ApiService::class.java)
        }
    }
}
