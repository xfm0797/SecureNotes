package com.example.securenotes.di

import com.example.securenotes.data.backup.AndroidBackupDataSource
import com.example.securenotes.data.crypto.CryptoManager
import com.example.securenotes.data.preferences.SecurityPreferences
import com.example.securenotes.data.util.SystemAuthClock
import com.example.securenotes.domain.repository.AuthClock
import com.example.securenotes.data.repository.NoteRepositoryImpl
import com.example.securenotes.domain.repository.BackupDataSource
import com.example.securenotes.domain.repository.CredentialStore
import com.example.securenotes.domain.repository.NoteCipher
import com.example.securenotes.domain.repository.NoteRepository
import com.example.securenotes.domain.repository.PasswordHasher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {

    @Binds
    @Singleton
    abstract fun bindNoteRepository(impl: NoteRepositoryImpl): NoteRepository

    @Binds
    @Singleton
    abstract fun bindBackupDataSource(impl: AndroidBackupDataSource): BackupDataSource

    @Binds
    @Singleton
    abstract fun bindPasswordHasher(impl: CryptoManager): PasswordHasher

    @Binds
    @Singleton
    abstract fun bindCredentialStore(impl: SecurityPreferences): CredentialStore

    @Binds
    @Singleton
    abstract fun bindNoteCipher(impl: CryptoManager): NoteCipher

    @Binds
    @Singleton
    abstract fun bindAuthClock(impl: SystemAuthClock): AuthClock
}
